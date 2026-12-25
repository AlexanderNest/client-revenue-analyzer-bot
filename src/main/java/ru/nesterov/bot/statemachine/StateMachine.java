package ru.nesterov.bot.statemachine;

import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.TransitionDefinition;
import ru.nesterov.bot.statemachine.dto.TransitionDescription;
import ru.nesterov.bot.statemachine.dto.TransitionProcessor;
import ru.nesterov.bot.statemachine.dto.TransitionRenderer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Статическое описание графа переходов одного сценария.
 * Не хранит состояние или память конкретного пользователя — эти данные живут в StatefulSession.
 */
public class StateMachine<STATE extends Enum<STATE>, MEMORY> {
    private final STATE initialState;
    private final Map<TransitionDescription<STATE>, TransitionDefinition<STATE, MEMORY>> transitions =
            new ConcurrentHashMap<>();

    public StateMachine(STATE initialState) {
        this.initialState = initialState;
    }

    public STATE getInitialState() {
        return initialState;
    }

    public StateMachine<STATE, MEMORY> addTransition(STATE state,
                                                    Action action,
                                                    STATE nextState,
                                                    TransitionProcessor<STATE, MEMORY> processor,
                                                    TransitionRenderer<STATE, MEMORY> renderer,
                                                    boolean terminal) {
        transitions.put(new TransitionDescription<>(state, action),
                new TransitionDefinition<>(nextState, processor, renderer, terminal));
        return this;
    }

    /** Ожидаемые действия строго для переданного состояния. */
    public List<Action> getExpectedActions(STATE currentState) {
        return transitions.keySet().stream()
                .filter(description -> description.getState().equals(currentState))
                .map(TransitionDescription::getAction)
                .distinct()
                .toList();
    }

    /** Поиск перехода строго по паре currentState + action. */
    public TransitionDefinition<STATE, MEMORY> getTransition(STATE currentState, Action action) {
        return transitions.get(new TransitionDescription<>(currentState, action));
    }
}
