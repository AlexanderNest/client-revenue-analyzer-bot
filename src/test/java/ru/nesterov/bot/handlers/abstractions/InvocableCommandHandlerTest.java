package ru.nesterov.bot.handlers.abstractions;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class InvocableCommandHandlerTest {
    private static final String COMMAND = "Тестовая команда";

    private final ClientRevenueAnalyzerIntegrationClient client = mock(ClientRevenueAnalyzerIntegrationClient.class);
    private InvocableCommandHandler handler;
    private ButtonCallbackService callbackService;

    @BeforeEach
    void setUp() {
        handler = new InvocableCommandHandler() {
            @Override
            public String getCommand() {
                return COMMAND;
            }

            @Override
            public List<PartialBotApiMethod<?>> handle(Update update) {
                return List.of();
            }
        };
        callbackService = new ButtonCallbackService(List.of(handler));
        HandlerTestSupport.setField(handler, "client", client);
        HandlerTestSupport.setField(handler, "buttonCallbackService", callbackService);
        HandlerTestSupport.setField(handler, "objectMapper", new ObjectMapper());
    }

    @Test
    void isApplicableMatchesExactCommandMessage() {
        assertTrue(handler.isApplicable(HandlerTestSupport.messageUpdate(1L, 1L, COMMAND)));
    }

    @Test
    void isApplicableRejectsDifferentCommandMessage() {
        assertFalse(handler.isApplicable(HandlerTestSupport.messageUpdate(1L, 1L, "Другая команда")));
    }

    @Test
    void isApplicableMatchesShortCallbackWithOwnCommand() {
        String data = callbackService.getTelegramButtonCallbackString(callback(COMMAND, "value"));
        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, data)));
    }

    @Test
    void isApplicableMatchesCallbackValueEqualToOwnCommand() {
        String data = callbackService.getTelegramButtonCallbackString(callback("OTHER", COMMAND));
        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, data)));
    }

    @Test
    void isApplicableRejectsForeignCallback() {
        String data = callbackService.getTelegramButtonCallbackString(callback("OTHER", "value"));
        assertFalse(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, data)));
    }

    @Test
    void isApplicableMatchesJsonCallbackWithOwnCommand() {
        String json = "{\"command\":\"" + COMMAND + "\",\"value\":\"value\"}";
        assertTrue(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, json)));
    }

    @Test
    void isApplicableRejectsMalformedJsonCallback() {
        assertFalse(handler.isApplicable(HandlerTestSupport.callbackUpdate(1L, 1L, "{invalid json")));
    }

    @Test
    void getClientNamesKeyboardReturnsNotFoundMessageForEmptyClients() {
        when(client.getActiveClients(anyLong())).thenReturn(List.of());

        SendMessage message = (SendMessage) handler.getClientNamesKeyboard(
                HandlerTestSupport.messageUpdate(8L, 1L, "x"), "Выберите").get(0);

        assertEquals("Нет доступных клиентов", message.getText());
    }

    @Test
    void getClientNamesKeyboardSortsClientNamesCaseInsensitively() {
        GetActiveClientResponse b = clientNamed("бета");
        GetActiveClientResponse a = clientNamed("Альфа");
        GetActiveClientResponse c = clientNamed("Витя");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(b, a, c));

        SendMessage message = (SendMessage) handler.getClientNamesKeyboard(
                HandlerTestSupport.messageUpdate(8L, 1L, "x"), "Выберите").get(0);
        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();

        assertEquals(List.of("Альфа", "бета", "Витя"),
                markup.getKeyboard().stream().map(r -> r.get(0).getText()).toList());
        assertEquals(3, markup.getKeyboard().size());
    }

    private GetActiveClientResponse clientNamed(String name) {
        GetActiveClientResponse response = new GetActiveClientResponse();
        response.setName(name);
        return response;
    }

    private ButtonCallback callback(String command, String value) {
        ButtonCallback callback = new ButtonCallback();
        callback.setCommand(command);
        callback.setValue(value);
        return callback;
    }
}
