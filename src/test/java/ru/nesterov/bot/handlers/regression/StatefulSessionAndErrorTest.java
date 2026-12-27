package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.CreateClientResponse;
import ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient.CreateClientHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getYearBusynessStatistics.GetYearBusynessStatisticsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.makeEventsBackupHandler.MakeEventsBackupHandler;
import ru.nesterov.bot.handlers.service.StatefulSessionService;
import ru.nesterov.bot.session.StatefulSession;
import ru.nesterov.bot.statemachine.ActionService;
import ru.nesterov.bot.statemachine.dto.Action;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class StatefulSessionAndErrorTest extends StatefulRegressionBaseTest {

    @Autowired
    private StatefulSessionService sessionService;
    @Autowired
    private CreateClientHandler createClientHandler;
    @Autowired
    private MakeEventsBackupHandler makeEventsBackupHandler;
    @Autowired
    private GetYearBusynessStatisticsHandler yearBusynessHandler;

    @Test
    void oneSessionPerChatNewCommandReplacesAndFinishRemoves() {
        String before = sessionService.getSession(chatId).map(StatefulSession::getSessionId).orElse(null);
        assertEquals(null, before);

        dispatch(text(createClientHandler.getCommand()));
        String firstSessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();

        // Повторный запуск той же или другой команды не создаёт вторую сессию для чата
        dispatch(text(createClientHandler.getCommand()));
        StatefulSession<?, ?> replaced = sessionService.getSession(chatId).orElseThrow();
        assertNotEquals(firstSessionId, replaced.getSessionId());

        // Новая команда заменяет сессию другим обработчиком
        var q = singleSend(dispatch(text(makeEventsBackupHandler.getCommand())));
        StatefulSession<?, ?> secondHandlerSession = sessionService.getSession(chatId).orElseThrow();
        assertEquals(makeEventsBackupHandler, secondHandlerSession.getHandler());
        assertNotEquals(replaced.getSessionId(), secondHandlerSession.getSessionId());

        // FINISH (ветка отказа — терминальная) удаляет сессию
        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(q.getReplyMarkup(), false)));
        assertEquals("Вы отказались от выполнения резервного копирования событий", singleEdit(finish).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "После FINISH сессия должна удаляться");
    }

    @Test
    void cancelRemovesSessionAndChatsAreIsolated() {
        long otherChat = nextChatId();
        dispatch(text(createClientHandler.getCommand()));
        dispatch(text(otherChat, userId, createClientHandler.getCommand()));

        String otherSessionId = sessionService.getSession(otherChat).orElseThrow().getSessionId();
        assertTrue(sessionService.getSession(chatId).isPresent());

        dispatch(text("/cancel"));
        assertTrue(sessionService.getSession(chatId).isEmpty());
        assertEquals(otherSessionId, sessionService.getSession(otherChat).orElseThrow().getSessionId());
    }

    @Test
    void userFriendlyExceptionResetsSessionAndAllowsImmediateRestart() {
        // Невалидный год вызывает UserFriendlyException("Введите корректный год")
        dispatch(text(yearBusynessHandler.getCommand()));
        List<PartialBotApiMethod<?>> error = dispatch(text("не-год"));
        assertEquals("Введите корректный год", singleSend(error).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "UserFriendlyException должен завершать сессию");
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void backendExceptionResetsSessionAndAllowsImmediateRestart() {
        when(client.createClient(anyString(), any())).thenThrow(new RuntimeException("Backend 500"));
        dispatch(text(createClientHandler.getCommand()));
        dispatch(text("Маша"));
        dispatch(text("100"));
        dispatch(text("desc"));
        dispatch(text("123"));
        var q = singleSend(dispatch(text("Telegram")));
        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(q.getReplyMarkup(), false)));
        assertEquals("Возникла ошибка. Обратитесь к разработчику", singleSend(finish).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "Ошибка backend должна сбрасывать сессию");
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void conflictEndsSessionAndAllowsImmediateRestart() {
        when(client.createClient(anyString(), any())).thenReturn(CreateClientResponse.builder()
                .responseCode(HttpStatus.CONFLICT.value())
                .errorMessage("Имя занято")
                .build());
        dispatch(text(createClientHandler.getCommand()));
        dispatch(text("Маша"));
        dispatch(text("100"));
        dispatch(text("desc"));
        dispatch(text("123"));
        var q = singleSend(dispatch(text("Telegram")));
        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(q.getReplyMarkup(), true)));
        assertEquals("Имя занято", singleSend(finish).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "После CONFLICT сессия не должна оставаться активной");
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void invalidInputParseErrorResetsSession() {
        dispatch(text(createClientHandler.getCommand()));
        dispatch(text("Маша"));
        List<PartialBotApiMethod<?>> error = dispatch(text("стоимость-буквами"));
        assertEquals("Возникла ошибка. Обратитесь к разработчику", singleSend(error).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "Ошибка разбора ввода должна удалять сессию");
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void undefinedActionResetsSession() {
        dispatch(text(makeEventsBackupHandler.getCommand()));
        // На шаге подтверждения ожидаются только CALLBACK_TRUE / CALLBACK_FALSE — пришло нераспознаваемое значение
        String sessionId = sessionService.getSession(chatId).orElseThrow().getSessionId();
        String data = buttonCallbackService.getTelegramButtonCallbackString(
                callbackOf(makeEventsBackupHandler.getCommand(), "совершенно-другое-действие", sessionId));
        List<PartialBotApiMethod<?>> result = dispatch(rawCallback(data));
        assertNotNull(singleSend(result));
        assertTrue(sessionService.getSession(chatId).isEmpty(), "Невозможность определить Action должна сбрасывать сессию");
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void missingTransitionResetsSession() {
        ActionService original = (ActionService) ReflectionTestUtils.getField(createClientHandler, "actionService");
        ActionService stubbed = mock(ActionService.class);
        // Возвращаем действие, для которого в текущем состоянии нет перехода
        when(stubbed.defineTheAction(any(), any(), any())).thenReturn(Action.CALLBACK_PREV);
        ReflectionTestUtils.setField(createClientHandler, "actionService", stubbed);
        try {
            List<PartialBotApiMethod<?>> result = createClientHandler.handle(text("Любой текст"));
            assertEquals("Возникла ошибка. Обратитесь к разработчику", singleSend(result).getText());
            assertTrue(sessionService.getSession(chatId).isEmpty(), "Отсутствие перехода должно сбрасывать сессию");
        } finally {
            ReflectionTestUtils.setField(createClientHandler, "actionService", original);
        }
        assertCanStartOtherScenarioImmediately();
    }

    @Test
    void renderExceptionResetsSessionAndAllowsImmediateRestart() {
        GetYearBusynessStatisticsResponse broken = new GetYearBusynessStatisticsResponse();
        broken.setMonths(null); // formatYearStatistics вызовет NPE внутри render
        broken.setDays(Map.of());
        when(client.getYearBusynessStatistics(anyLong(), org.mockito.ArgumentMatchers.anyInt())).thenReturn(broken);

        dispatch(text(yearBusynessHandler.getCommand()));
        List<PartialBotApiMethod<?>> result = dispatch(text("2025"));
        assertEquals("Возникла ошибка. Обратитесь к разработчику", singleSend(result).getText());
        assertTrue(sessionService.getSession(chatId).isEmpty(), "Ошибка в render должна удалять сессию");
        assertCanStartOtherScenarioImmediately();
    }

    private void assertCanStartOtherScenarioImmediately() {
        List<PartialBotApiMethod<?>> started = dispatch(text(createClientHandler.getCommand()));
        assertEquals("Введите имя", singleSend(started).getText());
        assertTrue(sessionService.getSession(chatId).isPresent());
        assertEquals(createClientHandler, sessionService.getSession(chatId).orElseThrow().getHandler());
        sessionService.removeSession(chatId);
    }

    private ru.nesterov.bot.handlers.callback.ButtonCallback callbackOf(String command, String value, String sessionId) {
        ru.nesterov.bot.handlers.callback.ButtonCallback cb = new ru.nesterov.bot.handlers.callback.ButtonCallback();
        cb.setCommand(command);
        cb.setValue(value);
        cb.setSessionId(sessionId);
        return cb;
    }
}
