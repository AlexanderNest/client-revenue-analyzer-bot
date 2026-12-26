package ru.nesterov.bot.handlers.implementation.invocable.stateful.makeEventsBackupHandler;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.MakeEventsBackupResponse;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.time.format.DateTimeFormatter;
import java.util.List;

@Component
@Slf4j
public class MakeEventsBackupHandler extends StatefulCommandHandler<State, ru.nesterov.bot.dto.MakeEventsBackupRequest> {

    public MakeEventsBackupHandler() {
        super(State.STARTED, ru.nesterov.bot.dto.MakeEventsBackupRequest.class);
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.WAITING_FOR_CONFIRMATION, this::renderApproveBackup);
        addTerminalTransition(State.WAITING_FOR_CONFIRMATION, Action.CALLBACK_TRUE, State.FINISH,
                this::processBackup, this::renderBackupResult);
        addTerminalTransition(State.WAITING_FOR_CONFIRMATION, Action.CALLBACK_FALSE, State.FINISH,
                this::renderBackupCancelled);
    }

    private List<PartialBotApiMethod<?>> renderApproveBackup(StepContext<State, ru.nesterov.bot.dto.MakeEventsBackupRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Выполнить резервное копирование событий?");
    }

    private void processBackup(StepContext<State, ru.nesterov.bot.dto.MakeEventsBackupRequest> ctx) {
        ctx.setResult(client.makeEventsBackup(TelegramUpdateUtils.getChatId(ctx.getUpdate())));
    }

    private List<PartialBotApiMethod<?>> renderBackupCancelled(StepContext<State, ru.nesterov.bot.dto.MakeEventsBackupRequest> ctx) {
        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                "Вы отказались от выполнения резервного копирования событий", null);
    }

    private List<PartialBotApiMethod<?>> renderBackupResult(StepContext<State, ru.nesterov.bot.dto.MakeEventsBackupRequest> ctx) {
        MakeEventsBackupResponse response = (MakeEventsBackupResponse) ctx.getResult();
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm");

        String message;
        if (response.getIsBackupMade()) {
            message = String.format("Резервная копия событий (%d шт.) в период с %s по %s сохранена",
                    response.getSavedEventsCount(), response.getFrom().format(formatter), response.getTo().format(formatter));
        } else {
            message = String.format("Выполнить резервное копирование событий возможно по прошествии %d минут(ы)",
                    response.getCooldownMinutes());
        }

        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()), message, null);
    }

    @Override
    public String getCommand() {
        return "Создать бэкап событий";
    }
}
