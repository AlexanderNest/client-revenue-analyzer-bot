package ru.nesterov.bot.handlers.implementation.invocable;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.abstractions.Priority;
import ru.nesterov.bot.handlers.service.StatefulSessionService;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;

@Component
public class CancelCommandHandler extends InvocableCommandHandler {
    private final StatefulSessionService sessionService;

    public CancelCommandHandler(StatefulSessionService sessionService) {
        this.sessionService = sessionService;
    }

    @Override
    public List<PartialBotApiMethod<?>> handle(Update update) {
        long chatId = TelegramUpdateUtils.getChatId(update);
        sessionService.reset(chatId);
        return getPlainSendMessage(chatId, "Контекст сброшен");
    }

    @Override
    public Priority getPriority() {
        return Priority.HIGHEST;
    }

    @Override
    public String getCommand() {
        return "/cancel";
    }
}
