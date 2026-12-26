package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.DeleteClientDto;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.DeleteClientHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.makeEventsBackupHandler.MakeEventsBackupHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientHandler;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.handlers.service.StatefulSessionService;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.statemachine.dto.TransitionDefinition;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatefulCallbackAndTransitionTest extends StatefulRegressionBaseTest {

    @Autowired
    private StatefulSessionService sessionService;
    @Autowired
    private MakeEventsBackupHandler backupHandler;
    @Autowired
    private DeleteClientHandler deleteClientHandler;
    @Autowired
    private UpdateClientHandler updateClientHandler;
    @Autowired
    private ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.InlineCalendarBuilder calendarBuilder;

    @Test
    void currentSessionIdIsAccepted() {
        List<PartialBotApiMethod<?>> start = dispatch(text(backupHandler.getCommand()));
        var message = singleSend(start);
        String sessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();

        for (InlineKeyboardButton button : flatButtons(message.getReplyMarkup())) {
            assertEquals(sessionId, extractCallback(button).getSessionId());
        }

        List<PartialBotApiMethod<?>> result = dispatch(callback(approveButton(message.getReplyMarkup(), false)));
        assertEquals("Вы отказались от выполнения резервного копирования событий", singleEdit(result).getText());
    }

    @Test
    void oldSessionIdRejectedEvenForSameCommandAndSameState() {
        List<PartialBotApiMethod<?>> firstRun = dispatch(text(backupHandler.getCommand()));
        InlineKeyboardButton oldYesButton = approveButton(singleSend(firstRun).getReplyMarkup(), true);
        String firstSessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();

        // Новый запуск той же команды: то же состояние ожидания подтверждения, но новый sessionId
        List<PartialBotApiMethod<?>> secondRun = dispatch(text(backupHandler.getCommand()));
        String secondSessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();
        assertNotEquals(firstSessionId, secondSessionId);

        List<PartialBotApiMethod<?>> staleResult = dispatch(callback(oldYesButton));
        assertInstanceOf(AnswerCallbackQuery.class, staleResult.get(0), "Устаревший callback отклоняется уведомлением");
        verify(client, never()).makeEventsBackup(org.mockito.ArgumentMatchers.anyLong());
        assertEquals(secondSessionId, sessionService.getSession(chatId).orElseThrow().getSessionId());

        // Текущая сессия при этом продолжает работать
        InlineKeyboardButton freshYes = approveButton(singleSend(secondRun).getReplyMarkup(), true);
        when(client.makeEventsBackup(chatId)).thenReturn(
                ru.nesterov.bot.dto.MakeEventsBackupResponse.builder().isBackupMade(false).cooldownMinutes(5).build());
        List<PartialBotApiMethod<?>> ok = dispatch(callback(freshYes));
        assertTrue(singleEdit(ok).getText().contains("5"));
        verify(client, times(1)).makeEventsBackup(chatId);
    }

    @Test
    void callbackWithoutActiveSessionOrFromAnotherHandlerIsRejected() {
        ButtonCallback noSession = new ButtonCallback();
        noSession.setCommand(backupHandler.getCommand());
        noSession.setValue("true");
        noSession.setSessionId("deadbeef");
        List<PartialBotApiMethod<?>> rejected = backupHandler.handle(
                rawCallback(buttonCallbackService.getTelegramButtonCallbackString(noSession)));
        assertInstanceOf(AnswerCallbackQuery.class, rejected.get(0));
        assertTrue(sessionService.getSession(chatId).isEmpty());

        // Активен сценарий бэкапа, а пришла кнопка другого обработчика (даже с его sessionId)
        dispatch(text(backupHandler.getCommand()));
        String activeSessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();
        ButtonCallback otherCommand = new ButtonCallback();
        otherCommand.setCommand(deleteClientHandler.getCommand());
        otherCommand.setValue("true");
        otherCommand.setSessionId(activeSessionId);
        List<PartialBotApiMethod<?>> otherRes = backupHandler.handle(
                rawCallback(buttonCallbackService.getTelegramButtonCallbackString(otherCommand)));
        assertInstanceOf(AnswerCallbackQuery.class, otherRes.get(0));
        assertEquals(backupHandler.getInitialState().toString() != null, sessionService.getSession(chatId).isPresent());
        verify(client, never()).deleteClient(org.mockito.ArgumentMatchers.anyLong(), anyString());
    }

    @Test
    void nonStatefulCallbackStillWorksWhileSessionIsActive() {
        dispatch(text(backupHandler.getCommand()));
        assertTrue(sessionService.getSession(chatId).isPresent());

        ButtonCallback plainCallback = new ButtonCallback();
        plainCallback.setCommand("Узнать неоплаченные события");
        plainCallback.setValue("Узнать неоплаченные события");
        // Без sessionId — обычная не-stateful кнопка
        when(client.getUnpaidEvents(chatId)).thenReturn(List.of());
        List<PartialBotApiMethod<?>> result = dispatch(callback(plainCallback));
        assertEquals("Нет неоплаченных событий", singleSend(result).getText());
        // Не-stateful callback не сбрасывает активный stateful-сценарий чата
        assertTrue(sessionService.getSession(chatId).isPresent());
    }

    @Test
    void buttonCallbackRoundTripsColonsAndEnforces64ByteLimitInBytes() {
        InvocableCommandHandler h1 = mock(InvocableCommandHandler.class);
        when(h1.getCommand()).thenReturn("Узнать доход");
        InvocableCommandHandler h2 = mock(InvocableCommandHandler.class);
        when(h2.getCommand()).thenReturn("Длинная команда");
        ButtonCallbackService service = new ButtonCallbackService(List.of(h1, h2));

        ButtonCallback withColon = new ButtonCallback();
        withColon.setCommand("Узнать доход");
        withColon.setValue("calendar:main:sub:value");
        withColon.setSessionId("a1b2c3d4");
        String encoded = service.getTelegramButtonCallbackString(withColon);
        ButtonCallback decoded = service.buildButtonCallback(encoded);
        assertEquals("Узнать доход", decoded.getCommand());
        assertEquals("calendar:main:sub:value", decoded.getValue());
        assertEquals("a1b2c3d4", decoded.getSessionId());

        // Без sessionId формат обратно совместим с прежним commandId:value
        ButtonCallback plain = new ButtonCallback();
        plain.setCommand("Узнать доход");
        plain.setValue("value:with:colons");
        String plainEncoded = service.getTelegramButtonCallbackString(plain);
        assertEquals("0:value:with:colons", plainEncoded);
        ButtonCallback plainDecoded = service.buildButtonCallback(plainEncoded);
        assertEquals("value:with:colons", plainDecoded.getValue());
        assertNull(plainDecoded.getSessionId());

        // Типичные callback с sessionId — в пределах 64 байт, в том числе календарные
        var calendar = calendarBuilder.createCalendarMarkup(LocalDate.now(), "Сформировать PDF-отчет", buttonCallbackService);
        for (var row : calendar.getKeyboard()) {
            for (InlineKeyboardButton button : row) {
                if ("ignore".equals(button.getCallbackData())) continue;
                ButtonCallback cb = buttonCallbackService.buildButtonCallback(button.getCallbackData());
                cb.setSessionId("a1b2c3d4");
                String s = buttonCallbackService.getTelegramButtonCallbackString(cb);
                assertTrue(s.getBytes(StandardCharsets.UTF_8).length <= 64, "Превышен лимит: " + s);
            }
        }

        // 40 кириллических символов = 80 байт в UTF-8, хотя длина строки меньше 64 символов
        String longCyrillic = "Я".repeat(40);
        ButtonCallback tooLong = new ButtonCallback();
        tooLong.setCommand("Узнать доход");
        tooLong.setValue(longCyrillic);
        assertTrue(tooLong.getValue().length() < 64);
        assertThrows(IllegalArgumentException.class, () -> service.getTelegramButtonCallbackString(tooLong));
    }

    @Test
    void stateMachineExposesOnlyCurrentStateActionsAndBranchesExplicitly() {
        Set<Action> deleteExpected = Set.copyOf(deleteClientHandler.getStateMachineDefinition()
                .getExpectedActions(ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.State.APPROVE_DELETING));
        assertEquals(Set.of(Action.CALLBACK_TRUE, Action.CALLBACK_FALSE), deleteExpected);

        var updateMachine = updateClientHandler.getStateMachineDefinition();
        var nameYes = updateMachine.getTransition(
                ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.State.APPROVE_NAME_CHANGE,
                Action.CALLBACK_TRUE);
        var nameNo = updateMachine.getTransition(
                ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.State.APPROVE_NAME_CHANGE,
                Action.CALLBACK_FALSE);
        assertEquals(ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.State.CHANGE_NAME, nameYes.getNextState());
        assertEquals(ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.State.APPROVE_PRICE_CHANGE, nameNo.getNextState());
    }

    @Test
    void processMutatesMemoryAndCallsBackendWhileRenderUsesNewStateAndMemory() {
        var machine = deleteClientHandler.getStateMachineDefinition();
        var state = ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.State.APPROVE_DELETING;
        TransitionDefinition<ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.State, DeleteClientDto> def =
                machine.getTransition(state, Action.CALLBACK_TRUE);

        DeleteClientDto memory = new DeleteClientDto();
        memory.setClientName("Маша");
        StepContext<ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.State, DeleteClientDto> ctx =
                new StepContext<>(text("ignored"), memory, state, def.getNextState());

        // process вызывает бизнес-операцию и ничего не возвращает (вопрос следующего шага не формируется)
        def.getProcessor().process(ctx);
        verify(client, times(1)).deleteClient(userId, "Маша");
        assertEquals(ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.State.FINISH, ctx.getCurrentState());

        // render получает новое состояние и ту же память и формирует финальный ответ без повторного вызова backend
        List<PartialBotApiMethod<?>> rendered = def.getRenderer().render(ctx);
        assertEquals("Пользователь Маша успешно удален.", singleSend(rendered).getText());
        verify(client, times(1)).deleteClient(userId, "Маша");
    }
}
