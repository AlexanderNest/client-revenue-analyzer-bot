package ru.nesterov.bot.handlers.service;

import org.junit.jupiter.api.Test;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.invocable.GetActiveClientsHandler;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

class ButtonCallbackServiceTest {
    private final GetActiveClientsHandler handler = new GetActiveClientsHandler();
    private final ButtonCallbackService service = new ButtonCallbackService(List.of(handler));

    @Test
    void buildButtonCallbackReturnsEmptyObjectForNullData() {
        ButtonCallback result = service.buildButtonCallback(null);

        assertNull(result.getCommand());
        assertNull(result.getValue());
        assertNull(result.getSessionId());
    }

    @Test
    void buildButtonCallbackTreatsDataWithoutColonAsValueOnly() {
        ButtonCallback result = service.buildButtonCallback("ignore");

        assertEquals("ignore", result.getValue());
        assertNull(result.getCommand());
    }

    @Test
    void roundTripPreservesCommandValueAndSessionId() {
        ButtonCallback callback = new ButtonCallback();
        callback.setCommand(handler.getCommand());
        callback.setValue("Простое значение");
        callback.setSessionId("12345678");

        ButtonCallback decoded = service.buildButtonCallback(service.getTelegramButtonCallbackString(callback));

        assertEquals(callback.getCommand(), decoded.getCommand());
        assertEquals(callback.getValue(), decoded.getValue());
        assertEquals(callback.getSessionId(), decoded.getSessionId());
    }

    @Test
    void roundTripPreservesColonsInsideValue() {
        ButtonCallback callback = new ButtonCallback();
        callback.setCommand(handler.getCommand());
        callback.setValue("Имя: с двоеточием");

        ButtonCallback decoded = service.buildButtonCallback(service.getTelegramButtonCallbackString(callback));

        assertEquals("Имя: с двоеточием", decoded.getValue());
    }

    @Test
    void buildButtonCallbackSupportsJsonPayloadWithSessionId() {
        String json = "{\"command\":\"" + handler.getCommand() + "\",\"value\":\"v\",\"sessionId\":\"s1\"}";

        ButtonCallback result = service.buildButtonCallback(json);

        assertEquals(handler.getCommand(), result.getCommand());
        assertEquals("s1", result.getSessionId());
    }

    @Test
    void buildButtonCallbackReturnsEmptyObjectForMalformedJson() {
        assertNull(service.buildButtonCallback("{broken").getCommand());
    }

    @Test
    void callbackDataOfExactly64BytesIsAllowed() {
        ButtonCallback callback = new ButtonCallback();
        callback.setCommand(handler.getCommand());
        callback.setSessionId("12345678");
        int prefixLength = "0~12345678:".getBytes(StandardCharsets.UTF_8).length;
        callback.setValue("a".repeat(64 - prefixLength));

        String encoded = service.getTelegramButtonCallbackString(callback);

        assertEquals(64, encoded.getBytes(StandardCharsets.UTF_8).length);
    }

    @Test
    void callbackDataOver64Utf8BytesIsRejected() {
        ButtonCallback callback = new ButtonCallback();
        callback.setCommand(handler.getCommand());
        callback.setSessionId("12345678");
        int prefixLength = "0~12345678:".getBytes(StandardCharsets.UTF_8).length;
        callback.setValue("a".repeat(65 - prefixLength));

        assertThrows(IllegalArgumentException.class, () -> service.getTelegramButtonCallbackString(callback));
    }
}
