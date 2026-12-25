package ru.nesterov.bot.handlers.statemachine;

import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import ru.nesterov.bot.statemachine.StateMachine;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.TransitionDefinition;

import java.util.List;

public class StateMachineTest {

    @Test
    void expectedActionsAndTransitionDependOnCurrentStateOnly() {
        StateMachine<StateTest, MemoryTest> machine = new StateMachine<>(StateTest.STARTED);
        machine.addTransition(StateTest.STARTED, Action.COMMAND_INPUT, StateTest.WAITING_INPUT, null, ctx -> List.of(), false);
        machine.addTransition(StateTest.WAITING_INPUT, Action.ANY_STRING, StateTest.STARTED, null, ctx -> List.of(), true);

        List<Action> startedExpected = machine.getExpectedActions(StateTest.STARTED);
        Assertions.assertEquals(List.of(Action.COMMAND_INPUT), startedExpected);

        List<Action> waitingExpected = machine.getExpectedActions(StateTest.WAITING_INPUT);
        Assertions.assertEquals(List.of(Action.ANY_STRING), waitingExpected);

        TransitionDefinition<StateTest, MemoryTest> definition = machine.getTransition(StateTest.STARTED, Action.COMMAND_INPUT);
        Assertions.assertNotNull(definition);
        Assertions.assertEquals(StateTest.WAITING_INPUT, definition.getNextState());
        Assertions.assertTrue(machine.getTransition(StateTest.WAITING_INPUT, Action.COMMAND_INPUT) == null);
        Assertions.assertTrue(machine.getTransition(StateTest.WAITING_INPUT, Action.ANY_STRING).isTerminal());
    }
}
