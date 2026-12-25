package ru.nesterov.bot.statemachine.dto;

/**
 * Бизнес-часть перехода: разбор ввода, изменение memory и вызов операций backend.
 * Не формирует сообщение следующего шага.
 */
@FunctionalInterface
public interface TransitionProcessor<STATE, MEMORY> {
    void process(StepContext<STATE, MEMORY> context);
}
