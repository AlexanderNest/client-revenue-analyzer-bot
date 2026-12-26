package ru.nesterov.bot.statemachine.dto;

import lombok.Value;

@Value
public class TransitionDefinition<STATE, MEMORY> {
    STATE nextState;
    TransitionProcessor<STATE, MEMORY> processor;
    TransitionRenderer<STATE, MEMORY> renderer;
    boolean terminal;
}
