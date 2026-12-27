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
                this::processClientName, this::renderApproveNameChange);

        addTransition(State.APPROVE_NAME_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_PRICE_CHANGE,
                this::renderEditApprovePriceChange);
        addTransition(State.APPROVE_NAME_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_NAME,
                this::renderAskNewName);
        addTransition(State.CHANGE_NAME, Action.ANY_STRING, State.APPROVE_PRICE_CHANGE,
                this::processNewName, this::renderApprovePriceChange);

        addTransition(State.APPROVE_PRICE_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_DESCRIPTION_CHANGE,
                this::renderEditApproveDescriptionChange);
        addTransition(State.APPROVE_PRICE_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_PRICE,
                this::renderAskNewPrice);
        addTransition(State.CHANGE_PRICE, Action.ANY_STRING, State.APPROVE_DESCRIPTION_CHANGE,
                this::processPricePerHour, this::renderApproveDescriptionChange);

        addTransition(State.APPROVE_DESCRIPTION_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_PHONE_CHANGE,
                this::renderEditApprovePhoneChange);
        addTransition(State.APPROVE_DESCRIPTION_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_DESCRIPTION,
                this::renderAskNewDescription);
        addTransition(State.CHANGE_DESCRIPTION, Action.ANY_STRING, State.APPROVE_PHONE_CHANGE,
                this::processDescription, this::renderApprovePhoneChange);

        addTransition(State.APPROVE_PHONE_CHANGE, Action.CALLBACK_FALSE, State.APPROVE_ACQUISITION_SOURCE_CHANGE,
                this::renderEditApproveAcquisitionSourceChange);
        addTransition(State.APPROVE_PHONE_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_PHONE,
                this::renderAskNewPhone);
        addTransition(State.CHANGE_PHONE, Action.ANY_STRING, State.APPROVE_ACQUISITION_SOURCE_CHANGE,
                this::processPhone, this::renderApproveAcquisitionSourceChange);

        addTerminalTransition(State.APPROVE_ACQUISITION_SOURCE_CHANGE, Action.CALLBACK_FALSE, State.FINISH,
                this::processUpdateClient, this::renderUpdatedClientEdit);
        addTransition(State.APPROVE_ACQUISITION_SOURCE_CHANGE, Action.CALLBACK_TRUE, State.CHANGE_ACQUISITION_SOURCE,
                this::renderAskNewAcquisitionSource);
        addTerminalTransition(State.CHANGE_ACQUISITION_SOURCE, Action.ANY_STRING, State.FINISH,
                this::processAcquisitionSourceAndUpdateClient, this::renderUpdatedClientPlain);
    }

    private void processClientName(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setClientName(callbackValue(ctx));
    }

    private List<PartialBotApiMethod<?>> renderApproveNameChange(StepContext<State, UpdateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить имя клиента?");
    }

    private List<PartialBotApiMethod<?>> renderEditApprovePriceChange(StepContext<State, UpdateClientRequest> ctx) {
        return editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить стоимость за час клиента?");
    }

    private List<PartialBotApiMethod<?>> renderAskNewName(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, "Введите новое имя:");
    }

    private void processNewName(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setNewName(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderApprovePriceChange(StepContext<State, UpdateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить стоимость за час клиента?");
    }

    private List<PartialBotApiMethod<?>> renderEditApproveDescriptionChange(StepContext<State, UpdateClientRequest> ctx) {
        return editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить описание клиента?");
    }

    private List<PartialBotApiMethod<?>> renderAskNewPrice(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, "Введите новую стоимость клиента за час: ");
    }

    private void processPricePerHour(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setPricePerHour(Integer.parseInt(ctx.getUpdate().getMessage().getText()));
    }

    private List<PartialBotApiMethod<?>> renderApproveDescriptionChange(StepContext<State, UpdateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить описание клиента?");
    }

    private List<PartialBotApiMethod<?>> renderEditApprovePhoneChange(StepContext<State, UpdateClientRequest> ctx) {
        return editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить номер телефона клиента?");
    }

    private List<PartialBotApiMethod<?>> renderAskNewDescription(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, "Введите новое описание клиента: ");
    }

    private void processDescription(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setDescription(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderApprovePhoneChange(StepContext<State, UpdateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить номер телефона клиента?");
    }

    private List<PartialBotApiMethod<?>> renderUpdatedClientEdit(StepContext<State, UpdateClientRequest> ctx) {
        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                formatUpdateClients((UpdateClientResponse) ctx.getResult()), null);
    }

    private List<PartialBotApiMethod<?>> renderAskNewPhone(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, "Введите новый номер телефона: ");
    }

    private void processPhone(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setPhone(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderEditApproveAcquisitionSourceChange(StepContext<State, UpdateClientRequest> ctx) {
        return editCurrentApproveKeyboardMessage(ctx.getUpdate(), "Обновить источник?");
    }

    private List<PartialBotApiMethod<?>> renderApproveAcquisitionSourceChange(StepContext<State, UpdateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Обновить источник?");
    }

    private List<PartialBotApiMethod<?>> renderAskNewAcquisitionSource(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, "Введите новый источник: ");
    }

    private void processAcquisitionSourceAndUpdateClient(StepContext<State, UpdateClientRequest> ctx) {
        ctx.getMemory().setAcquisitionSource(ctx.getUpdate().getMessage().getText());
        processUpdateClient(ctx);
    }

    private List<PartialBotApiMethod<?>> renderUpdatedClientPlain(StepContext<State, UpdateClientRequest> ctx) {
        return renderPlain(ctx, formatUpdateClients((UpdateClientResponse) ctx.getResult()));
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
                "Номер телефона: " + response.getPhone(),
                "Источник: " + response.getAcquisitionSource()
        );
    }
}