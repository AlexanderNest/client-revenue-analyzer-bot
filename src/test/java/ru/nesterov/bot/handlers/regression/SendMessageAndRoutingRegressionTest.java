package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.nesterov.bot.dto.GetAllUsersByRoleAndSourceResponse;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.dto.Role;
import ru.nesterov.bot.handlers.abstractions.CommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.GetUnpaidEventsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.adminsHandlers.AdminOperationGroupingHandler;
import ru.nesterov.bot.handlers.implementation.invocable.adminsHandlers.SendMessageToUsersHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient.CreateClientHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createUser.CreateUserHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.DeleteClientHandler;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SendMessageAndRoutingRegressionTest extends StatefulRegressionBaseTest {
    @Autowired
    private SendMessageToUsersHandler broadcastHandler;
    @Autowired
    private AdminOperationGroupingHandler adminGroupingHandler;
    @Autowired
    private GetUnpaidEventsHandler getUnpaidEventsHandler;
    @Autowired
    private CreateClientHandler createClientHandler;
    @Autowired
    private DeleteClientHandler deleteClientHandler;
    @Autowired
    private CreateUserHandler createUserHandler;

    @Test
    void broadcastSupportsMultipleEditsAndSkipsBrokenRecipientWithoutLosingOthers() {
        GetAllUsersByRoleAndSourceResponse usersResponse = new GetAllUsersByRoleAndSourceResponse();
        usersResponse.setUserIds(List.of("101", "broken-id", "102"));
        when(client.getUsersIdByRoleAndSource(anyLong(), eq(Role.USER), eq("telegram")))
                .thenReturn(usersResponse);

        assertChatAndText(singleSend(dispatch(text(broadcastHandler.getCommand()))), "Введите текст рассылки");
        SendMessage q1 = singleSend(dispatch(text("Первый вариант")));
        assertEquals("Редактировать сообщение?", q1.getText());
        assertKeyboardRows(q1, "Да|Нет");

        // CALLBACK_TRUE в текущей логике ведёт к редактированию текста
        assertChatAndText(singleSend(dispatch(callback(approveButton(q1.getReplyMarkup(), true)))),
                "Введите исправленный текст рассылки");
        SendMessage q2 = singleSend(dispatch(text("Второй вариант")));
        assertEquals("Редактировать сообщение?", q2.getText());
        assertChatAndText(singleSend(dispatch(callback(approveButton(q2.getReplyMarkup(), true)))),
                "Введите исправленный текст рассылки");
        SendMessage q3 = singleSend(dispatch(text("Финальный текст")));

        List<PartialBotApiMethod<?>> result = dispatch(callback(approveButton(q3.getReplyMarkup(), false)));
        List<SendMessage> messages = sendMessages(result);
        assertEquals(3, messages.size(), "Два валидных получателя + финальное сообщение админу: " + messages);

        assertEquals("101", messages.get(0).getChatId());
        assertEquals("Финальный текст", messages.get(0).getText());
        assertEquals("102", messages.get(1).getChatId());
        assertEquals("Финальный текст", messages.get(1).getText());
        assertEquals(String.valueOf(chatId), messages.get(2).getChatId());
        assertEquals("Рассылка завершена", messages.get(2).getText());

        verify(client).getUsersIdByRoleAndSource(chatId, Role.USER, "telegram");
    }

    @Test
    void broadcastIsVisibleOnlyInAdminGroupingForAdminRole() {
        GetUserResponse admin = GetUserResponse.builder().userId(userId).username("u").role(Role.ADMIN).build();
        when(client.getUserByUsername(org.mockito.ArgumentMatchers.any())).thenReturn(admin);
        assertTrue(adminGroupingHandler.isDisplayed(text("Администрирование")));

        GetUserResponse regular = GetUserResponse.builder().userId(userId).username("u").role(Role.USER).build();
        when(client.getUserByUsername(org.mockito.ArgumentMatchers.any())).thenReturn(regular);
        assertFalse(adminGroupingHandler.isDisplayed(text("Администрирование")));
        List<SendMessage> adminKeyboard = sendMessages(adminGroupingHandler.handle(text("Администрирование")));
        assertEquals(1, adminKeyboard.size());
    }

    @Test
    void activeScenarioInterceptsInputAndNewCommandReplacesIt() {
        assertInstanceOf(CreateClientHandler.class, handlerService.getHandler(text(createClientHandler.getCommand())));
        dispatch(text(createClientHandler.getCommand()));
        CommandHandler active = handlerService.getHandler(text("Имя клиента"));
        assertInstanceOf(CreateClientHandler.class, active);

        // Ввод другой команды полностью отменяет сценарий создания клиента
        when(client.getActiveClients(anyLong())).thenReturn(List.of());
        List<PartialBotApiMethod<?>> replaced = dispatch(text(deleteClientHandler.getCommand()));
        assertChatAndText(singleSend(replaced), "Нет доступных клиентов");
        assertEquals(DeleteClientHandler.class, handlerService.getHandler(text("Ещё ввод")).getClass());
    }

    @Test
    void cancelFreesChatAndAfterFinishOldContextIsNotUsed() {
        dispatch(text(createClientHandler.getCommand()));
        assertInstanceOf(CreateClientHandler.class, handlerService.getHandler(text("Аня")));

        List<PartialBotApiMethod<?>> cancelResult = dispatch(text("/cancel"));
        assertChatAndText(singleSend(cancelResult), "Контекст сброшен");
        assertInstanceOf(ru.nesterov.bot.handlers.implementation.UndefinedHandler.class,
                handlerService.getHandler(text("Аня")));

        // Не-stateful команда продолжает выбираться как прежде
        assertInstanceOf(GetUnpaidEventsHandler.class, handlerService.getHandler(text(getUnpaidEventsHandler.getCommand())));
    }

    @Test
    void unregisteredUserIsDirectedToCreateUserHandler() {
        when(client.getUserByUsername(org.mockito.ArgumentMatchers.any())).thenReturn(null);
        assertEquals(createUserHandler, handlerService.getHandler(text(createClientHandler.getCommand())));
    }

    @Test
    void afterFinishingScenarioChatIsFreeForOtherCommands() {
        // Сбрасываем сценарий через новую команду после нескольких шагов
        dispatch(text(createClientHandler.getCommand()));
        dispatch(text("Иван"));
        CommandHandler other = handlerService.getHandler(text(getUnpaidEventsHandler.getCommand()));
        assertInstanceOf(GetUnpaidEventsHandler.class, other);
        verify(client, never()).createClient(anyString(), org.mockito.ArgumentMatchers.any());
    }
}
