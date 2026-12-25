package ru.nesterov.bot.handlers.service;

import jakarta.annotation.Nullable;
import jakarta.annotation.PostConstruct;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.nesterov.bot.dto.GetUserRequest;
import ru.nesterov.bot.handlers.abstractions.CommandHandler;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.abstractions.Priority;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.UndefinedHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createUser.CreateUserHandler;
import ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient;
import ru.nesterov.bot.session.StatefulSession;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Stream;

@Component
@Slf4j
public class HandlersService {
    private final List<CommandHandler> highestPriorityCommandHandlers;
    private final List<CommandHandler> normalPriorityCommandHandlers;
    private final List<CommandHandler> lowestPriorityCommandHandlers;

    private final UndefinedHandler undefinedHandler;
    private final CreateUserHandler createUserHandler;
    private final ClientRevenueAnalyzerIntegrationClient integrationClient;
    private final StatefulSessionService sessionService;
    private final ButtonCallbackService buttonCallbackService;

    private final List<StatefulCommandHandler<?, ?>> statefulCommandHandlers;
    private final List<InvocableCommandHandler> invocableCommandHandlers;

    private final List<CommandHandler> commandHandlers;

    public HandlersService(List<CommandHandler> commandHandlers,
                           List<StatefulCommandHandler<?, ?>> statefulCommandHandlers,
                           UndefinedHandler undefinedHandler,
                           CreateUserHandler createUserHandler,
                           ClientRevenueAnalyzerIntegrationClient integrationClient,
                           List<InvocableCommandHandler> invocableCommandHandlers,
                           StatefulSessionService sessionService,
                           ButtonCallbackService buttonCallbackService) {
        this.commandHandlers = commandHandlers;
        this.statefulCommandHandlers = statefulCommandHandlers;
        this.integrationClient = integrationClient;
        this.invocableCommandHandlers = invocableCommandHandlers;
        this.undefinedHandler = undefinedHandler;
        this.createUserHandler = createUserHandler;
        this.sessionService = sessionService;
        this.buttonCallbackService = buttonCallbackService;

        highestPriorityCommandHandlers = commandHandlers.stream()
                .filter(ch -> ch.getPriority() == Priority.HIGHEST)
                .toList();

        normalPriorityCommandHandlers = commandHandlers.stream()
                .filter(ch -> ch.getPriority() == Priority.NORMAL)
                .toList();

        lowestPriorityCommandHandlers = commandHandlers.stream()
                .filter(ch -> ch.getPriority() == Priority.LOWEST)
                .toList();
    }

    @PostConstruct
    private void logHandlersInfo() {
        log.info("Зарегистрировано обработчиков: {}", commandHandlers.size());

        log.info("Обработчики с высоким приоритетом (HIGHEST):");
        logHandlerList(highestPriorityCommandHandlers);

        log.info("Обработчики с нормальным приоритетом (NORMAL):");
        logHandlerList(normalPriorityCommandHandlers);

        log.info("Обработчики с низким приоритетом (LOWEST):");
        logHandlerList(lowestPriorityCommandHandlers);

        log.info("Stateful обработчики:");
        logHandlerList(statefulCommandHandlers);

        log.info("Invocable обработчики:");
        logHandlerList(invocableCommandHandlers);
    }

    @Nullable
    public CommandHandler getHandler(Update update) {
        if (isUnregisteredUser(update)) {
            return createUserHandler;
        }

        long chatId = TelegramUpdateUtils.getChatId(update);

        if (isCommandUpdate(update)) {
            sessionService.reset(chatId);
            return selectByPriority(update);
        }

        Optional<StatefulSession<?, ?>> activeSession = sessionService.getSession(chatId);
        if (activeSession.isPresent()) {
            StatefulCommandHandler<?, ?> activeHandler =
                    (StatefulCommandHandler<?, ?>) activeSession.get().getHandler();

            if (update.getCallbackQuery() != null) {
                ButtonCallback callback = buttonCallbackService.buildButtonCallback(update.getCallbackQuery().getData());
                if (callback.getSessionId() != null || activeHandler.getCommand().equals(callback.getCommand())) {
                    return activeHandler;
                }
            } else {
                return activeHandler;
            }
        }

        return selectByPriority(update);
    }

    private CommandHandler selectByPriority(Update update) {
        CommandHandler selected = Stream.of(highestPriorityCommandHandlers, normalPriorityCommandHandlers, lowestPriorityCommandHandlers)
                .map(handlers -> selectHandler(handlers, update))
                .filter(Objects::nonNull)
                .findFirst()
                .orElse(null);

        if (selected != null) {
            return selected;
        }

        log.warn("Не удалось найти Handler для этого Update [{}]", update);
        return undefinedHandler;
    }

    private boolean isUnregisteredUser(Update update) {
        GetUserRequest getUserRequest = new GetUserRequest();
        getUserRequest.setUsername(String.valueOf(TelegramUpdateUtils.getUserId(update)));
        return integrationClient.getUserByUsername(getUserRequest) == null;
    }

    private CommandHandler selectHandler(List<CommandHandler> commandHandlers, Update update) {
        return commandHandlers.stream()
                .filter(handler -> handler.isApplicable(update))
                .findFirst()
                .orElse(null);
    }

    private boolean isCommandUpdate(Update update) {
        String text = update.getMessage() != null ? update.getMessage().getText() : null;
        return text != null
                && invocableCommandHandlers.stream().anyMatch(handler -> handler.getCommand().equals(text));
    }

    private void logHandlerList(List<? extends CommandHandler> handlers) {
        if (handlers.isEmpty()) {
            log.info("  - Нет обработчиков");
            return;
        }

        for (CommandHandler handler : handlers) {
            String name = handler.getClass().getSimpleName();
            String command = "";
            if (handler instanceof InvocableCommandHandler invocableHandler) {
                command = " (" + invocableHandler.getCommand() + ")";
            }
            log.info("  - {}{}{}", name, command, isStateful(handler) ? " [stateful]" : "");
        }
    }

    private boolean isStateful(CommandHandler handler) {
        return handler instanceof StatefulCommandHandler;
    }
}
