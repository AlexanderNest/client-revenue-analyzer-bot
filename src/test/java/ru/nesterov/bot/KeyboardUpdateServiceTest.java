package ru.nesterov.bot;

import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.nesterov.bot.config.BotProperties;
import ru.nesterov.bot.handlers.implementation.invocable.UpdateUserControlButtonsHandler;
import ru.nesterov.bot.handlers.HandlerTestSupport;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class KeyboardUpdateServiceTest {
    private final StringRedisTemplate redisTemplate = mock(StringRedisTemplate.class);
    @SuppressWarnings("unchecked")
    private final ValueOperations<String, String> valueOps = mock(ValueOperations.class);
    private final UpdateUserControlButtonsHandler handler = mock(UpdateUserControlButtonsHandler.class);

    @Test
    void autoUpdateEnabledAlwaysReturnsKeyboardWithoutRedis() {
        BotProperties properties = new BotProperties();
        properties.setControlButtonsAutoUpdateEnabled(true);
        KeyboardUpdateService service = new KeyboardUpdateService(redisTemplate, properties, handler);
        List<PartialBotApiMethod<?>> expected = List.of(mock(PartialBotApiMethod.class));
        when(handler.handle(any(Update.class))).thenReturn(expected);

        Update update = HandlerTestSupport.messageUpdate(5L, 10L, "cmd");
        assertEquals(expected, service.getUpdateKeyboard(update));
        verify(redisTemplate, never()).hasKey(anyString());
    }

    @Test
    void autoUpdateDisabledSkipsKeyboardWhenRedisKeyExists() {
        BotProperties properties = new BotProperties();
        properties.setControlButtonsAutoUpdateEnabled(false);
        KeyboardUpdateService service = new KeyboardUpdateService(redisTemplate, properties, handler);
        when(redisTemplate.hasKey("keyboard:last-update:5")).thenReturn(true);

        assertTrue(service.getUpdateKeyboard(HandlerTestSupport.messageUpdate(5L, 10L, "cmd")).isEmpty());
        verify(handler, never()).handle(any());
    }

    @Test
    void autoUpdateDisabledRefreshesKeyboardAndSavesTimestampWhenKeyMissing() {
        BotProperties properties = new BotProperties();
        properties.setControlButtonsAutoUpdateEnabled(false);
        properties.setControlButtonsUpdateIntervalHours(3L);
        KeyboardUpdateService service = new KeyboardUpdateService(redisTemplate, properties, handler);
        when(redisTemplate.hasKey("keyboard:last-update:5")).thenReturn(false);
        when(redisTemplate.opsForValue()).thenReturn(valueOps);
        List<PartialBotApiMethod<?>> expected = List.of(mock(PartialBotApiMethod.class));
        when(handler.handle(any(Update.class))).thenReturn(expected);

        assertEquals(expected, service.getUpdateKeyboard(HandlerTestSupport.messageUpdate(5L, 10L, "cmd")));
        verify(valueOps).set(eq("keyboard:last-update:5"), anyString(), eq(3L), eq(TimeUnit.HOURS));
    }
}
