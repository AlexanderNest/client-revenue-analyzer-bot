package ru.nesterov.bot.statemachine;

import org.junit.jupiter.api.Test;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.invocable.GetActiveClientsHandler;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.statemachine.dto.Action;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;

class ActionServiceTest {
    private final ActionService actionService = new ActionService();
    private final ButtonCallbackService callbackService = new ButtonCallbackService(
            List.of(new GetActiveClientsHandler(), new ActionStubHandler())
    );

    ActionServiceTest() {
        HandlerTestSupport.setField(actionService, "buttonCallbackService", callbackService);
    }

    @Test
    void textCommandInputMatchedOnlyWhenExpected() {
        String cmd = "Команда";
        assertEquals(Action.COMMAND_INPUT,
                actionService.defineTheAction(cmd, text(cmd), List.of(Action.COMMAND_INPUT)));
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction(cmd, text(cmd), List.of(Action.CALLBACK_DATE)));
    }

    @Test
    void booleanTextAliasesMapToSpecificOrGenericActions() {
        for (String yes : List.of("да", "ДА", "true", "yes")) {
            assertEquals(Action.TRUE, actionService.defineTheAction("cmd", text(yes), List.of(Action.TRUE)));
        }
        for (String no : List.of("нет", "НЕТ", "false", "No")) {
            assertEquals(Action.FALSE, actionService.defineTheAction("cmd", text(no), List.of(Action.FALSE)));
        }
        assertEquals(Action.ANY_BOOLEAN,
                actionService.defineTheAction("cmd", text("да"), List.of(Action.ANY_BOOLEAN)));
        assertEquals(Action.ANY_BOOLEAN,
                actionService.defineTheAction("cmd", text("нет"), List.of(Action.ANY_BOOLEAN)));
    }

    @Test
    void numericAndStringTextInputFallback() {
        assertEquals(Action.ANY_NUMBER, actionService.defineTheAction("cmd", text("2026"), List.of(Action.ANY_NUMBER)));
        assertEquals(Action.ANY_STRING, actionService.defineTheAction("cmd", text("abc"), List.of(Action.ANY_STRING)));
        assertEquals(Action.ANY_STRING, actionService.defineTheAction("cmd", text("123"), List.of(Action.ANY_STRING)));
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction("cmd", text("123"), List.of(Action.COMMAND_INPUT)));
    }

    @Test
    void callbackBooleanAndCalendarValuesMapToExpectedActions() {
        assertEquals(Action.CALLBACK_TRUE,
                actionService.defineTheAction("cmd", callback("true"), List.of(Action.CALLBACK_TRUE)));
        assertEquals(Action.CALLBACK_FALSE,
                actionService.defineTheAction("cmd", callback("false"), List.of(Action.CALLBACK_FALSE)));
        assertEquals(Action.ANY_CALLBACK_BOOLEAN,
                actionService.defineTheAction("cmd", callback("yes"), List.of(Action.ANY_CALLBACK_BOOLEAN)));
        assertEquals(Action.CALLBACK_PREV,
                actionService.defineTheAction("cmd", callback("Prev"), List.of(Action.CALLBACK_PREV)));
        assertEquals(Action.CALLBACK_NEXT,
                actionService.defineTheAction("cmd", callback("Next"), List.of(Action.CALLBACK_NEXT)));
        assertEquals(Action.CALLBACK_TODAY,
                actionService.defineTheAction("cmd", callback("Today"), List.of(Action.CALLBACK_TODAY)));
    }

    @Test
    void callbackDateValidationAndFallback() {
        assertEquals(Action.CALLBACK_DATE,
                actionService.defineTheAction("cmd", callback("2026-12-26"), List.of(Action.CALLBACK_DATE)));
        assertEquals(Action.ANY_CALLBACK_INPUT,
                actionService.defineTheAction("cmd", callback("2026-13-40"), List.of(Action.ANY_CALLBACK_INPUT)));
        assertEquals(Action.ANY_CALLBACK_INPUT,
                actionService.defineTheAction("cmd", callback("not-a-date"), List.of(Action.ANY_CALLBACK_INPUT)));
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction("cmd", callback("not-a-date"), List.of(Action.CALLBACK_DATE)));
    }

    @Test
    void callbackCommandInputByValueAndJsonCallbacksSupported() {
        String command = new GetActiveClientsHandler().getCommand();
        assertEquals(Action.COMMAND_INPUT,
                actionService.defineTheAction(command, callback(command), List.of(Action.COMMAND_INPUT)));

        ButtonCallback cb = new ButtonCallback();
        cb.setCommand(command);
        cb.setValue(command);
        cb.setSessionId("abc123");
        String json = "{\"command\":\"" + command + "\",\"value\":\"" + command + "\"}";
        assertEquals(Action.COMMAND_INPUT,
                actionService.defineTheAction(command, jsonUpdate(json), List.of(Action.COMMAND_INPUT)));

        String mapped = callbackService.getTelegramButtonCallbackString(cb);
        assertEquals(Action.COMMAND_INPUT,
                actionService.defineTheAction(command, jsonUpdate(mapped), List.of(Action.COMMAND_INPUT)));
    }

    @Test
    void malformedJsonCallbackFallsBackToIllegalArgument() {
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction("cmd", jsonUpdate("{broken"), List.of(Action.COMMAND_INPUT)));
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction("cmd", jsonUpdate("ignore"), List.of(Action.COMMAND_INPUT)));
    }

    private org.telegram.telegrambots.meta.api.objects.Update text(String text) {
        return ru.nesterov.bot.handlers.HandlerTestSupport.messageUpdate(1L, 1L, text);
    }

    private org.telegram.telegrambots.meta.api.objects.Update callback(String value) {
        return HandlerTestSupport.callbackUpdate(1L, 1L, "0:" + value);
    }

    private org.telegram.telegrambots.meta.api.objects.Update jsonUpdate(String data) {
        return HandlerTestSupport.callbackUpdate(1L, 1L, data);
    }

    private static class ActionStubHandler extends GetActiveClientsHandler {
        @Override
        public String getCommand() {
            return "Stub";
        }
    }

    @Test
    void callbackBooleanAndCommandFallbackBranches() {
        assertEquals(Action.ANY_CALLBACK_INPUT,
                actionService.defineTheAction("cmd", callback("да"), List.of(Action.ANY_CALLBACK_INPUT)));
        assertThrows(IllegalArgumentException.class,
                () -> actionService.defineTheAction("cmd", callback("да"), List.of(Action.CALLBACK_DATE)));
        assertEquals(Action.CALLBACK_TRUE,
                actionService.defineTheAction("cmd", callback("yes"), List.of(Action.CALLBACK_TRUE)));
        assertEquals(Action.CALLBACK_DATE,
                actionService.defineTheAction("cmd", callback("2026-01-10"), List.of(Action.CALLBACK_DATE)));
        assertEquals(Action.ANY_CALLBACK_INPUT,
                actionService.defineTheAction("cmd", callback("2026-01-10"), List.of(Action.ANY_CALLBACK_INPUT)));
        assertEquals(Action.ANY_STRING,
                actionService.defineTheAction("cmd", text("нет"), List.of(Action.ANY_STRING)));
    }
}
