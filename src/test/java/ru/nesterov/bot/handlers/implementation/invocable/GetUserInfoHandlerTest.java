package ru.nesterov.bot.handlers.implementation.invocable;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GetUserInfoHandlerTest {
    private final ClientRevenueAnalyzerIntegrationClient client = mock(ClientRevenueAnalyzerIntegrationClient.class);
    private final GetUserInfoHandler handler = new GetUserInfoHandler();

    @BeforeEach
    void setUp() {
        HandlerTestSupport.setField(handler, "client", client);
    }

    @Test
    void returnsNotFoundMessageWhenUserDoesNotExistInSystem() {
        when(client.getUserByUsername(any())).thenReturn(null);

        SendMessage message = (SendMessage) handler.handle(
                HandlerTestSupport.messageUpdate(77L, 55L, handler.getCommand())).get(0);

        assertEquals("77", message.getChatId());
        assertEquals("Пользователь не найден в системе.", message.getText());
    }

    @Test
    void formatsUserInfoFromCallbackSenderUsername() {
        GetUserResponse user = new GetUserResponse();
        user.setUserId(900);
        when(client.getUserByUsername(any())).thenReturn(user);

        SendMessage message = (SendMessage) handler.handle(
                HandlerTestSupport.callbackUpdate(77L, 55L, "data", "petr_ivanov")).get(0);

        assertEquals("77", message.getChatId());
        assertEquals(String.join(System.lineSeparator(),
                "Информация о пользователе:", "Telegram ID: 55", "ID в системе: 900", "Username: petr_ivanov")
                + System.lineSeparator(), message.getText());
    }

    @Test
    void formatsUserInfoFromPlainMessageSenderUsernameWithoutCallbackQuery() {
        GetUserResponse user = new GetUserResponse();
        user.setUserId(900);
        when(client.getUserByUsername(any())).thenReturn(user);

        var update = HandlerTestSupport.messageUpdate(77L, 55L, handler.getCommand());
        update.getMessage().getFrom().setUserName("text_user");
        SendMessage message = (SendMessage) handler.handle(update).get(0);

        assertEquals(String.join(System.lineSeparator(),
                "Информация о пользователе:", "Telegram ID: 55", "ID в системе: 900", "Username: text_user")
                + System.lineSeparator(), message.getText());
    }
}
