package ru.nesterov.bot.statemachine.dto;

import lombok.Getter;
import lombok.Setter;
import org.telegram.telegrambots.meta.api.objects.Update;

/**
 * Контекст одного шага сценария.
 * Во время process и render currentState — это новое (целевое) состояние перехода.
 * Через result процесс передаёт результат вызова backend в render без повторного вызова.
 */
@Getter
public class StepContext<STATE, MEMORY> {
    private final Update update;
    private final MEMORY memory;
    private final STATE previousState;
    private final STATE currentState;
    @Setter
    private Object result;

    public StepContext(Update update, MEMORY memory, STATE previousState, STATE currentState) {
        this.update = update;
        this.memory = memory;
        this.previousState = previousState;
        this.currentState = currentState;
    }
}
