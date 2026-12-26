package ru.nesterov.bot.utils;

import org.junit.jupiter.api.Test;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.invocable.GetActiveClientsHandler;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;

import java.time.LocalDate;
import java.util.Calendar;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BotUtilsAndCallbackServiceTest {
    @Test
    void telegramUpdateUtilsReadsIdsFromMessageOrCallback() {
        var msgUpdate = ru.nesterov.bot.handlers.HandlerTestSupport.messageUpdate(101L, 202L, "text");
        assertEquals(101L, TelegramUpdateUtils.getChatId(msgUpdate));
        assertEquals(202L, TelegramUpdateUtils.getUserId(msgUpdate));
        assertEquals(42, TelegramUpdateUtils.getMessageId(msgUpdate));

        var cbUpdate = ru.nesterov.bot.handlers.HandlerTestSupport.callbackUpdate(303L, 404L, "x:y");
        assertEquals(303L, TelegramUpdateUtils.getChatId(cbUpdate));
        assertEquals(404L, TelegramUpdateUtils.getUserId(cbUpdate));
        assertEquals(42, TelegramUpdateUtils.getMessageId(cbUpdate));
    }

    @Test
    void monthUtilMatchesZeroBasedCalendarMonth() {
        assertEquals(Calendar.getInstance().get(Calendar.MONTH), MonthUtil.getCurrentMonth());
        assertEquals(LocalDate.now().getMonthValue() - 1, MonthUtil.getCurrentMonth());
    }

    @Test
    void buttonCallbackServiceRoundTripAndEdgeCases() {
        GetActiveClientsHandler handler = new GetActiveClientsHandler();
        ButtonCallbackService service = new ButtonCallbackService(List.of(handler));

        assertNull(service.buildButtonCallback(null).getCommand());
        assertEquals("ignore", service.buildButtonCallback("ignore").getValue());
        assertNull(service.buildButtonCallback("ignore").getCommand());

        ButtonCallback cb = new ButtonCallback();
        cb.setCommand(handler.getCommand());
        cb.setValue("Имя: с двоеточием");
        cb.setSessionId("12345678");
        String encoded = service.getTelegramButtonCallbackString(cb);
        ButtonCallback decoded = service.buildButtonCallback(encoded);
        assertEquals(handler.getCommand(), decoded.getCommand());
        assertEquals("Имя: с двоеточием", decoded.getValue());
        assertEquals("12345678", decoded.getSessionId());

        String json = "{\"command\":\"" + handler.getCommand() + "\",\"value\":\"v\",\"sessionId\":\"s1\"}";
        assertEquals("s1", service.buildButtonCallback(json).getSessionId());
        assertNull(service.buildButtonCallback("{broken").getCommand());
    }

    @Test
    void buttonCallbackServiceEnforcesTelegram64ByteLimit() {
        GetActiveClientsHandler handler = new GetActiveClientsHandler();
        ButtonCallbackService service = new ButtonCallbackService(List.of(handler));
        ButtonCallback cb = new ButtonCallback();
        cb.setCommand(handler.getCommand());
        cb.setSessionId("12345678");

        int prefixBytes = ("0~12345678:").getBytes(java.nio.charset.StandardCharsets.UTF_8).length;
        int remaining = 64 - prefixBytes;
        cb.setValue("a".repeat(remaining));
        String exact = service.getTelegramButtonCallbackString(cb);
        assertEquals(64, exact.getBytes(java.nio.charset.StandardCharsets.UTF_8).length);

        cb.setValue("а".repeat(remaining)); // кириллица 2 байта на символ -> гарантированно переполнит
        assertThrows(IllegalArgumentException.class, () -> service.getTelegramButtonCallbackString(cb));
    }
}
