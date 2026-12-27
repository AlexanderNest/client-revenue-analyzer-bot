package ru.nesterov.bot.utils;

import org.junit.jupiter.api.Test;
import ru.nesterov.bot.handlers.HandlerTestSupport;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TelegramUpdateUtilsTest {
    @Test
    void readsIdsFromPlainMessageUpdate() {
        var update = HandlerTestSupport.messageUpdate(101L, 202L, "text");

        assertEquals(101L, TelegramUpdateUtils.getChatId(update));
        assertEquals(202L, TelegramUpdateUtils.getUserId(update));
        assertEquals(42, TelegramUpdateUtils.getMessageId(update));
    }

    @Test
    void readsIdsFromCallbackQueryUpdate() {
        var update = HandlerTestSupport.callbackUpdate(303L, 404L, "x:y");

        assertEquals(303L, TelegramUpdateUtils.getChatId(update));
        assertEquals(404L, TelegramUpdateUtils.getUserId(update));
        assertEquals(42, TelegramUpdateUtils.getMessageId(update));
    }
}
