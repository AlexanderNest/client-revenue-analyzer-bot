package ru.nesterov.bot.statemachine.dto;

import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;

import java.util.List;

/**
 * Отображение перехода: сообщение для нового состояния и клавиатура (либо финальный ответ).
 */
@FunctionalInterface
public interface TransitionRenderer<STATE, MEMORY> {
    List<PartialBotApiMethod<?>> render(StepContext<STATE, MEMORY> context);
}
