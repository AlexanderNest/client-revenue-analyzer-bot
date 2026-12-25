package ru.nesterov.bot.handlers.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;

import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

@Component
@Slf4j
public class ButtonCallbackService {
    public static final int TELEGRAM_CALLBACK_DATA_MAX_BYTES = 64;
    private static final String SESSION_SEPARATOR = "~";

    private final Map<String, String> commandToIdMapping = new HashMap<>();
    private final Map<String, String> idToCommandMapping = new HashMap<>();
    private final ObjectMapper objectMapper = new ObjectMapper();

    public ButtonCallbackService(List<InvocableCommandHandler> commandHandlers) {
        for (int i = 0; i < commandHandlers.size(); i++) {
            commandToIdMapping.put(commandHandlers.get(i).getCommand(), String.valueOf(i));
            idToCommandMapping.put(String.valueOf(i), commandHandlers.get(i).getCommand());
        }
    }

    public String getTelegramButtonCallbackString(ButtonCallback buttonCallback) {
        String prefix = commandToIdMapping.getOrDefault(buttonCallback.getCommand(), buttonCallback.getCommand());
        StringBuilder builder = new StringBuilder(prefix);
        if (buttonCallback.getSessionId() != null) {
            builder.append(SESSION_SEPARATOR).append(buttonCallback.getSessionId());
        }
        builder.append(":").append(buttonCallback.getValue());
        String result = builder.toString();

        int byteLength = result.getBytes(StandardCharsets.UTF_8).length;
        if (byteLength > TELEGRAM_CALLBACK_DATA_MAX_BYTES) {
            throw new IllegalArgumentException(
                    "callback_data превышает лимит Telegram в " + TELEGRAM_CALLBACK_DATA_MAX_BYTES
                            + " байт (" + byteLength + "): " + result);
        }

        log.trace("Mapped [{}] to [{}]", buttonCallback.getCommand(), result);
        return result;
    }

    public ButtonCallback buildButtonCallback(String telegramButtonCallbackString) {
        ButtonCallback buttonCallback = new ButtonCallback();
        if (telegramButtonCallbackString == null) {
            return buttonCallback;
        }

        String trimmed = telegramButtonCallbackString.trim();
        if (trimmed.startsWith("{")) {
            try {
                return objectMapper.readValue(trimmed, ButtonCallback.class);
            } catch (Exception e) {
                log.debug("Не удалось разобрать JSON callback: {}", telegramButtonCallbackString);
                return buttonCallback;
            }
        }

        int colonIndex = trimmed.indexOf(':');
        if (colonIndex < 0) {
            // Служебные кнопки вроде "ignore" не несут команды и значения через разделитель
            buttonCallback.setValue(trimmed);
            return buttonCallback;
        }

        String commandPart = trimmed.substring(0, colonIndex);
        String value = trimmed.substring(colonIndex + 1);

        int sessionIndex = commandPart.indexOf(SESSION_SEPARATOR);
        if (sessionIndex >= 0) {
            buttonCallback.setSessionId(commandPart.substring(sessionIndex + 1));
            commandPart = commandPart.substring(0, sessionIndex);
        }

        buttonCallback.setCommand(idToCommandMapping.get(commandPart));
        buttonCallback.setValue(value);
        return buttonCallback;
    }
}
