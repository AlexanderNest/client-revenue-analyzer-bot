package ru.nesterov.bot.handlers.implementation.invocable.stateful.createUser;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.CreateUserRequest;
import ru.nesterov.bot.dto.CreateUserResponse;
import ru.nesterov.bot.dto.GetUserRequest;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;

/**
 * Процесс создания нового клиента для зарегистрированного пользователя
 */
@Slf4j
@Component
public class CreateUserHandler extends StatefulCommandHandler<State, CreateUserRequest> {

    public CreateUserHandler() {
        super(State.STARTED, CreateUserRequest.class);
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.ANY_STRING, State.MAIN_CALENDAR_INPUT,
                this::processCheckExistingUser, this::renderFirstStep);
        addTransition(State.MAIN_CALENDAR_INPUT, Action.ANY_STRING, State.CANCELLED_CALENDAR_ENABLED_QUESTION,
                this::processMainCalendar, this::renderCancelledCalendarQuestion);
        addTransition(State.CANCELLED_CALENDAR_ENABLED_QUESTION, Action.CALLBACK_TRUE, State.CANCELLED_CALENDAR_ID_INPUT,
                this::processCancelledCalendarEnabled, this::renderAskCancelledCalendarId);
        addTerminalTransition(State.CANCELLED_CALENDAR_ENABLED_QUESTION, Action.CALLBACK_FALSE, State.FINISH,
                this::processCancelledCalendarDisabled, this::renderRegisterResult);
        addTerminalTransition(State.CANCELLED_CALENDAR_ID_INPUT, Action.ANY_STRING, State.FINISH,
                this::processCancelledCalendarId, this::renderRegisterResult);
    }

    private void processCancelledCalendarEnabled(StepContext<State, CreateUserRequest> ctx) {
        ctx.getMemory().setCancelledCalendarEnabled(true);
    }

    private List<PartialBotApiMethod<?>> renderAskCancelledCalendarId(StepContext<State, CreateUserRequest> ctx) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                "Введите ID календаря с отмененными мероприятиями:");
    }

    private void processCancelledCalendarDisabled(StepContext<State, CreateUserRequest> ctx) {
        ctx.getMemory().setCancelledCalendarEnabled(false);
        processRegisterUser(ctx);
    }

    private void processCancelledCalendarId(StepContext<State, CreateUserRequest> ctx) {
        ctx.getMemory().setCancelledCalendarId(ctx.getUpdate().getMessage().getText());
        processRegisterUser(ctx);
    }

    @Override
    public String getCommand() {
        return "Зарегистрироваться в боте";
    }

    @Override
    public int getOrder() {
        return 10;
    }

    private void processCheckExistingUser(StepContext<State, CreateUserRequest> ctx) {
        GetUserRequest request = new GetUserRequest();
        request.setUsername(String.valueOf(TelegramUpdateUtils.getChatId(ctx.getUpdate())));
        ctx.setResult(client.getUserByUsername(request) != null);
    }

    private List<PartialBotApiMethod<?>> renderFirstStep(StepContext<State, CreateUserRequest> ctx) {
        long chatId = TelegramUpdateUtils.getChatId(ctx.getUpdate());
        if (Boolean.TRUE.equals(ctx.getResult())) {
            return getPlainSendMessage(chatId, "Вы уже зарегистрированы и можете пользоваться функциями бота");
        }
        return getPlainSendMessage(chatId,
                "Для начала работы необходимо зарегистрироваться. Следуйте инструкциям ниже.",
                "Введите ID основного календаря:");
    }

    private void processMainCalendar(StepContext<State, CreateUserRequest> ctx) {
        ctx.getMemory().setUserIdentifier(String.valueOf(TelegramUpdateUtils.getChatId(ctx.getUpdate())));
        ctx.getMemory().setMainCalendarId(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderCancelledCalendarQuestion(StepContext<State, CreateUserRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(),
                "Вы хотите сохранять информацию об отмененных мероприятиях с использованием второго календаря?");
    }

    private void processRegisterUser(StepContext<State, CreateUserRequest> ctx) {
        CreateUserRequest request = ctx.getMemory();
        request.setSource("telegram");
        ctx.setResult(client.createUser(request));
    }

    private List<PartialBotApiMethod<?>> renderRegisterResult(StepContext<State, CreateUserRequest> ctx) {
        CreateUserResponse response = (CreateUserResponse) ctx.getResult();
        String text = String.join(System.lineSeparator(),
                "Вы успешно зарегистрированы! ",
                "ID пользователя: " + response.getUserIdentifier(),
                "ID основного календаря: " + response.getMainCalendarId(),
                "ID календаря с отмененными мероприятиями: " + response.getCancelledCalendarId());
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), text);
    }
}
