package ru.nesterov.bot.handlers.implementation;

import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.nesterov.bot.handlers.HandlerTestSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class UndefinedHandlerTest {
    private final UndefinedHandler handler = new UndefinedHandler();

    @Test
    void handleReturnsUnknownCommandMessageToChat() {
        SendMessage message = (SendMessage) handler.handle(
                HandlerTestSupport.messageUpdate(33L, 1L, "непонятный ввод")).get(0);

        assertEquals("33", message.getChatId());
        assertEquals("Неизвестная команда", message.getText());
    }

    @Test
    void isApplicableIsAlwaysFalse() {
        assertFalse(handler.isApplicable(HandlerTestSupport.messageUpdate(33L, 1L, "непонятный ввод")));
        assertFalse(handler.isApplicable(HandlerTestSupport.callbackUpdate(33L, 1L, "0:any")));
    }
}
