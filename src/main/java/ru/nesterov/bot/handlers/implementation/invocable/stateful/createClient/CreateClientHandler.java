package ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient;

import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.CreateClientRequest;
import ru.nesterov.bot.dto.CreateClientResponse;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.text.SimpleDateFormat;
import java.util.List;

/**
 * Процесс регистрации нового пользователя
 */
@Slf4j
@Component
public class CreateClientHandler extends StatefulCommandHandler<State, CreateClientRequest> {

    public CreateClientHandler() {
        super(State.STARTED, CreateClientRequest.class);
    }

    @Override
    public String getCommand() {
        return "Добавить клиента";
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.NAME_INPUT, this::renderAskName);
        addTransition(State.NAME_INPUT, Action.ANY_STRING, State.PRICE_INPUT,
                this::processName, this::renderAskPrice);
        addTransition(State.PRICE_INPUT, Action.ANY_STRING, State.DESCRIPTION_INPUT,
                this::processPrice, this::renderAskDescription);
        addTransition(State.DESCRIPTION_INPUT, Action.ANY_STRING, State.NUMBER_INPUT,
                this::processDescription, this::renderAskPhone);
        addTransition(State.NUMBER_INPUT, Action.ANY_STRING, State.ACQUISITION_SOURCE_INPUT,
                this::processPhone, this::renderAskAcquisitionSource);
        addTransition(State.ACQUISITION_SOURCE_INPUT, Action.ANY_STRING, State.CLIENT_NAME_GENERATION_INPUT,
                this::processAcquisitionSource, this::renderAskIdGeneration);

        addTerminalTransition(State.CLIENT_NAME_GENERATION_INPUT, Action.CALLBACK_TRUE, State.FINISH,
                this::processIdGenerationEnabled, this::renderCreateResult);
        addTerminalTransition(State.CLIENT_NAME_GENERATION_INPUT, Action.CALLBACK_FALSE, State.FINISH,
                this::processIdGenerationDisabled, this::renderCreateResult);
    }

    private void processName(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setName(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderAskPrice(StepContext<State, CreateClientRequest> ctx) {
        return renderPlain(ctx, "Введите стоимость за час");
    }

    private void processPrice(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setPricePerHour(Integer.parseInt(ctx.getUpdate().getMessage().getText()));
    }

    private List<PartialBotApiMethod<?>> renderAskDescription(StepContext<State, CreateClientRequest> ctx) {
        return renderPlain(ctx, "Введите описание");
    }

    private void processDescription(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setDescription(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderAskPhone(StepContext<State, CreateClientRequest> ctx) {
        return renderPlain(ctx, "Введите номер телефона");
    }

    private void processPhone(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setPhone(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderAskAcquisitionSource(StepContext<State, CreateClientRequest> ctx) {
        return renderPlain(ctx, "Введите источник");
    }

    private void processAcquisitionSource(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setAcquisitionSource(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderAskIdGeneration(StepContext<State, CreateClientRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(),
                "Включить генерацию нового имени, если клиент с таким именем уже существует?");
    }

    private void processIdGenerationEnabled(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setIdGenerationNeeded(getCallbackBoolean(ctx));
        processCreateClient(ctx);
    }

    private void processIdGenerationDisabled(StepContext<State, CreateClientRequest> ctx) {
        ctx.getMemory().setIdGenerationNeeded(Boolean.FALSE);
        processCreateClient(ctx);
    }

    private List<PartialBotApiMethod<?>> renderAskName(StepContext<State, CreateClientRequest> ctx) {
        return renderPlain(ctx, "Введите имя");
    }

    private List<PartialBotApiMethod<?>> renderPlain(StepContext<State, CreateClientRequest> ctx, String text) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), text);
    }

    private void processCreateClient(StepContext<State, CreateClientRequest> ctx) {
        long chatId = TelegramUpdateUtils.getChatId(ctx.getUpdate());
        CreateClientResponse response = client.createClient(String.valueOf(chatId), ctx.getMemory());
        ctx.setResult(response);
    }

    private List<PartialBotApiMethod<?>> renderCreateResult(StepContext<State, CreateClientRequest> ctx) {
        long chatId = TelegramUpdateUtils.getChatId(ctx.getUpdate());
        CreateClientResponse response = (CreateClientResponse) ctx.getResult();
        if (response.getResponseCode() == HttpStatus.CONFLICT.value()) {
            return getPlainSendMessage(chatId, response.getErrorMessage());
        }
        return getPlainSendMessage(chatId, formatCreateClientResponse(response));
    }

    private boolean getCallbackBoolean(StepContext<State, CreateClientRequest> ctx) {
        ButtonCallback callback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        return Boolean.parseBoolean(callback.getValue());
    }

    private String formatCreateClientResponse(CreateClientResponse response) {
        SimpleDateFormat formatter = new SimpleDateFormat("dd.MM.yyyy");
        return String.join(System.lineSeparator(),
                "Клиент успешно зарегистрирован!",
                "Имя: " + response.getName(),
                "Стоимость за час: " + response.getPricePerHour(),
                "Описание: " + response.getDescription(),
                "Дата начала встреч: " + formatter.format(response.getStartDate()),
                "Номер телефона: " + response.getPhone(),
                "Источник: " + response.getAcquisitionSource());
    }
}
