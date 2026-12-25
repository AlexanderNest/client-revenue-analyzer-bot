package ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;

import static ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.State.STARTED;

@Component
public class UpdateClientHandler extends StatefulCommandHandler<State, UpdateClientRequest> {
    public UpdateClientHandler() {
        super(STARTED, UpdateClientRequest.class);
    }

    @Override
    public String getCommand() {
        return "Обновить клиента";
    }

    @Override
    protected void initTransitions() {
        addTransition(STARTED, Action.COMMAND_INPUT, State.SELECT_CLIENT,
                this::renderSelectClient);

        addTransition(State.SELECT_CLIENT, Action.ANY_CALLBACK_INPUT, State.APPROVE_NAME_CHANGE,
                (ctx) -> ctx.getMemory().setClientName(callbackValue(ctx)),
                (ctx) -> getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить имя клиента?"));

        addTransition(State.APPROVE_NAME_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_PRICE_CHANGE,
                (ctx) -> editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить стоимость за час клиента?"));
        addTransition(State.APPROVE_NAME_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_NAME,
                (ctx) -> renderPlain(ctx, "Введите новое имя:"));
        addTransition(State.CHANGE_NAME, Action.ANY_STRING, State.APPROVE_PRICE_CHANGE,
                (ctx) -> ctx.getMemory().setNewName(ctx.getUpdate().getMessage().getText()),
                (ctx) -> getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить стоимость за час клиента?"));

        addTransition(State.APPROVE_PRICE_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_DESCRIPTION_CHANGE,
                (ctx) -> editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить описание клиента?"));
        addTransition(State.APPROVE_PRICE_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_PRICE,
                (ctx) -> renderPlain(ctx, "Введите новую стоимость клиента за час: "));
        addTransition(State.CHANGE_PRICE, Action.ANY_STRING, State.APPROVE_DESCRIPTION_CHANGE,
                (ctx) -> ctx.getMemory().setPricePerHour(Integer.parseInt(ctx.getUpdate().getMessage().getText())),
                (ctx) -> getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить описание клиента?"));

        addTransition(State.APPROVE_DESCRIPTION_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_PHONE_CHANGE,
                (ctx) -> editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить номер телефона клиента?"));
        addTransition(State.APPROVE_DESCRIPTION_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_DESCRIPTION,
                (ctx) -> renderPlain(ctx, "Введите новое описание клиента: "));
        addTransition(State.CHANGE_DESCRIPTION, Action.ANY_STRING, State.APPROVE_PHONE_CHANGE,
                (ctx) -> ctx.getMemory().setDescription(ctx.getUpdate().getMessage().getText()),
                (ctx) -> getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить номер телефона клиента?"));

        addTerminalTransition(State.APPROVE_PHONE_CHANGE, Action.CALLBACK_FALSE, State.FINISH,
                this::processUpdateClient,
                (ctx) -> editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                        TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                        formatUpdateClients((UpdateClientResponse) ctx.getResult()), null));
        addTransition(State.APPROVE_PHONE_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_PHONE,
                (ctx) -> renderPlain(ctx, "Введите новый номер телефона: "));
        addTerminalTransition(State.CHANGE_PHONE, Action.ANY_STRING, State.FINISH,
                (ctx) -> {
                    ctx.getMemory().setPhone(ctx.getUpdate().getMessage().getText());
                    processUpdateClient(ctx);
                },
                (ctx) -> renderPlain(ctx, formatUpdateClients((UpdateClientResponse) ctx.getResult())));
    }

    private List<PartialBotApiMethod<?>> renderSelectClient(StepContext<State, UpdateClientRequest> ctx) {
        return getClientNamesKeyboard(ctx.getUpdate(), "Выберите клиента для обновления данных:");
    }

    private void processUpdateClient(StepContext<State, UpdateClientRequest> ctx) {
        ctx.setResult(client.updateClient(TelegramUpdateUtils.getChatId(ctx.getUpdate()), ctx.getMemory()));
    }

    private String callbackValue(StepContext<State, UpdateClientRequest> ctx) {
        ButtonCallback buttonCallback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        return buttonCallback.getValue();
    }

    private List<PartialBotApiMethod<?>> renderPlain(StepContext<State, UpdateClientRequest> ctx, String text) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), text);
    }

    private String formatUpdateClients(UpdateClientResponse response) {
        return String.join(
                System.lineSeparator(),
                "Клиент успешно обновлен!",
                "Имя: " + response.getName(),
                "Стоимость за час: " + response.getPricePerHour(),
                "Описание: " + response.getDescription(),
                "Номер телефона: " + response.getPhone()
        );
    }
}
