package ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;

@Component
public class DeleteClientHandler extends StatefulCommandHandler<State, DeleteClientDto> {

    public DeleteClientHandler() {
        super(State.STARTED, DeleteClientDto.class);
    }

    @Override
    public String getCommand() {
        return "Удалить клиента";
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.SELECT_CLIENT,
                (ctx) -> getClientNamesKeyboard(ctx.getUpdate(), "Выберите клиента для удаления:"));

        addTransition(State.SELECT_CLIENT, Action.ANY_CALLBACK_INPUT, State.APPROVE_DELETING,
                (ctx) -> ctx.getMemory().setClientName(callbackValue(ctx)),
                (ctx) -> getApproveKeyBoardMessage(ctx.getUpdate(), "Подтвердите удаление"));

        addTerminalTransition(State.APPROVE_DELETING, Action.CALLBACK_TRUE, State.FINISH,
                (ctx) -> client.deleteClient(TelegramUpdateUtils.getUserId(ctx.getUpdate()), ctx.getMemory().getClientName()),
                (ctx) -> getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                        "Пользователь " + ctx.getMemory().getClientName() + " успешно удален."));

        addTerminalTransition(State.APPROVE_DELETING, Action.CALLBACK_FALSE, State.FINISH,
                (ctx) -> editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                        TelegramUpdateUtils.getMessageId(ctx.getUpdate()), "Пользователь не удален.", null));
    }

    private String callbackValue(StepContext<State, DeleteClientDto> ctx) {
        ButtonCallback buttonCallback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        return buttonCallback.getValue();
    }
}
