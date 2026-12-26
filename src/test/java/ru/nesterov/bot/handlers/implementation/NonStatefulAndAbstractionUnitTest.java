package ru.nesterov.bot.handlers.implementation;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.nesterov.bot.dto.AiAnalyzerResponse;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.dto.GetUnpaidEventsResponse;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.dto.Role;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.AiAnalyzerHandler;
import ru.nesterov.bot.handlers.implementation.invocable.GetUnpaidEventsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.GetUserInfoHandler;
import ru.nesterov.bot.handlers.implementation.invocable.adminsHandlers.AdminOperationGroupingHandler;
import ru.nesterov.bot.handlers.implementation.invocable.adminsHandlers.SendMessageToUsersHandler;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class NonStatefulAndAbstractionUnitTest {
    private final ClientRevenueAnalyzerIntegrationClient client = mock(ClientRevenueAnalyzerIntegrationClient.class);
    private final ButtonCallbackService callbackService = new ButtonCallbackService(List.of());

    @Test
    void getUserInfoReturnsNotFoundMessageWhenUserMissing() {
        GetUserInfoHandler handler = prepare(new GetUserInfoHandler());
        when(client.getUserByUsername(any())).thenReturn(null);

        List<PartialBotApiMethod<?>> result = handler.handle(HandlerTestSupport.messageUpdate(77L, 55L, handler.getCommand()));
        SendMessage message = (SendMessage) result.get(0);
        assertEquals("77", message.getChatId());
        assertEquals("Пользователь не найден в системе.", message.getText());
    }

    @Test
    void getUserInfoFormatsUserDataForCallbackAndForPlainMessage() {
        GetUserInfoHandler handler = prepare(new GetUserInfoHandler());
        GetUserResponse user = new GetUserResponse();
        user.setUserId(900);
        when(client.getUserByUsername(any())).thenReturn(user);

        List<PartialBotApiMethod<?>> fromCallback = handler.handle(
                HandlerTestSupport.callbackUpdate(77L, 55L, "data", "petr_ivanov"));
        String callbackText = ((SendMessage) fromCallback.get(0)).getText();
        assertTrue(callbackText.contains("Telegram ID: 55"));
        assertTrue(callbackText.contains("ID в системе: 900"));
        assertTrue(callbackText.contains("Username: petr_ivanov"));

        Update messageUpdate = HandlerTestSupport.messageUpdate(77L, 55L, handler.getCommand());
        messageUpdate.getMessage().getFrom().setUserName("text_user");
        String messageText = ((SendMessage) handler.handle(messageUpdate).get(0)).getText();
        assertTrue(messageText.contains("Username: text_user"));
    }

    @Test
    void undefinedHandlerAlwaysReturnsUnknownCommandAndIsNotApplicable() {
        UndefinedHandler handler = prepare(new UndefinedHandler());
        Update update = HandlerTestSupport.messageUpdate(33L, 1L, "непонятная команда");
        assertEquals("Неизвестная команда", ((SendMessage) handler.handle(update).get(0)).getText());
        assertFalse(handler.isApplicable(update));
    }

    @Test
    void aiAnalyzerReturnsContentFromBackend() {
        AiAnalyzerHandler handler = prepare(new AiAnalyzerHandler());
        AiAnalyzerResponse response = new AiAnalyzerResponse();
        response.setContent("Аналитика ИИ");
        when(client.getAiStatistics(12L)).thenReturn(response);

        SendMessage sent = (SendMessage) handler.handle(HandlerTestSupport.messageUpdate(12L, 99L, handler.getCommand())).get(0);
        assertEquals("Аналитика ИИ", sent.getText());
        assertEquals("12", sent.getChatId());
    }

    @Test
    void unpaidEventsFormatsListAndHandlesEmptyState() {
        GetUnpaidEventsHandler handler = prepare(new GetUnpaidEventsHandler());
        when(client.getUnpaidEvents(5L)).thenReturn(List.of());
        assertEquals("Нет неоплаченных событий",
                ((SendMessage) handler.handle(HandlerTestSupport.messageUpdate(5L, 5L, "cmd")).get(0)).getText());

        GetUnpaidEventsResponse event = new GetUnpaidEventsResponse();
        event.setSummary("Урок английского");
        event.setEventStart(LocalDateTime.of(2026, 12, 26, 15, 30));
        when(client.getUnpaidEvents(5L)).thenReturn(List.of(event));
        String text = ((SendMessage) handler.handle(HandlerTestSupport.messageUpdate(5L, 5L, "cmd")).get(0)).getText();
        assertTrue(text.contains("Неоплаченные события:"));
        assertTrue(text.contains("- Урок английского (26.12.2026 15:30)"));
    }

    @Test
    void invocableIsApplicableCoversTextShortCallbackValueAndJson() {
        InvocableCommandHandler handler = prepare(new GetActiveClientsCommandStub());
        ButtonCallbackService ownCallbackService = new ButtonCallbackService(List.of(handler));
        HandlerTestSupport.setField(handler, "buttonCallbackService", ownCallbackService);
        String command = handler.getCommand();

        assertTrue(handler.isApplicable(HandlerTestSupport.messageUpdate(1L, 1L, command)));
        assertFalse(handler.isApplicable(HandlerTestSupport.messageUpdate(1L, 1L, "другая команда")));
        assertFalse(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, "3:unrelated")));

        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L,
                ownCallbackService.getTelegramButtonCallbackString(callbackOf(command, "other")))));
        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L,
                ownCallbackService.getTelegramButtonCallbackString(callbackOf("OTHER", command)))));
        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L,
                "{\"command\":\"" + command + "\",\"value\":\"x\"}")));
        assertFalse(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, "{invalid json")));
    }

    @Test
    void clientNamesKeyboardHandlesEmptyAndSortsNamesCaseInsensitively() {
        InvocableCommandHandler handler = prepare(new GetActiveClientsCommandStub());
        when(client.getActiveClients(anyLong())).thenReturn(List.of());
        assertEquals("Нет доступных клиентов",
                ((SendMessage) handler.getClientNamesKeyboard(HandlerTestSupport.messageUpdate(8L, 1L, "x"), "Выберите").get(0)).getText());

        GetActiveClientResponse b = new GetActiveClientResponse(); b.setName("бета");
        GetActiveClientResponse a = new GetActiveClientResponse(); a.setName("Альфа");
        GetActiveClientResponse c = new GetActiveClientResponse(); c.setName("Витя");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(b, a, c));

        SendMessage message = (SendMessage) handler.getClientNamesKeyboard(HandlerTestSupport.messageUpdate(8L, 1L, "x"), "Выберите").get(0);
        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();
        assertEquals(List.of("Альфа", "бета", "Витя"),
                markup.getKeyboard().stream().map(r -> r.get(0).getText()).toList());
        assertEquals(3, markup.getKeyboard().size());
    }

    @Test
    void groupingHandlerChecksRoleAndBuildsMenuByOrder() throws Exception {
        SendMessageToUsersHandler child = new SendMessageToUsersHandler();
        var ctor = AdminOperationGroupingHandler.class.getDeclaredConstructor(SendMessageToUsersHandler.class);
        ctor.setAccessible(true);
        AdminOperationGroupingHandler group = ctor.newInstance(child);
        HandlerTestSupport.setField(group, "client", client);

        when(client.getUserByUsername(any())).thenReturn(null);
        Update update = HandlerTestSupport.messageUpdate(5L, 5L, group.getCommand());
        assertFalse(group.isDisplayed(update));

        GetUserResponse user = new GetUserResponse();
        user.setRole(Role.USER);
        when(client.getUserByUsername(any())).thenReturn(user);
        assertFalse(group.isDisplayed(update));

        user.setRole(Role.ADMIN);
        assertTrue(group.isDisplayed(update));
        assertTrue(group.isApplicable(update));
        assertFalse(group.isApplicable(HandlerTestSupport.callbackUpdate(5L, 5L, "x:y")));
        assertTrue(group.getCommand().equals("Администрирование"));
        verify(client, org.mockito.Mockito.times(3)).getUserByUsername(any());
    }

    private ru.nesterov.bot.handlers.callback.ButtonCallback callbackOf(String command, String value) {
        ru.nesterov.bot.handlers.callback.ButtonCallback cb = new ru.nesterov.bot.handlers.callback.ButtonCallback();
        cb.setCommand(command);
        cb.setValue(value);
        return cb;
    }

    private <T extends ru.nesterov.bot.handlers.abstractions.SendingMessageCommandHandler> T prepare(T handler) {
        HandlerTestSupport.setField(handler, "client", client);
        HandlerTestSupport.setField(handler, "buttonCallbackService", callbackService);
        HandlerTestSupport.setField(handler, "objectMapper", new ObjectMapper());
        return handler;
    }

    private static class GetActiveClientsCommandStub extends InvocableCommandHandler {
        @Override
        public String getCommand() {
            return "Тестовая команда";
        }

        @Override
        public List<PartialBotApiMethod<?>> handle(Update update) {
            return List.of();
        }
    }
}
