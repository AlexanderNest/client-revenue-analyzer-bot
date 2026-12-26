package ru.nesterov.bot.handlers.implementation.invocable.adminsHandlers;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.GetAllUsersByRoleAndSourceResponse;
import ru.nesterov.bot.dto.Role;
import ru.nesterov.bot.dto.SendMessageToUserRequest;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.ArrayList;
import java.util.List;

/**
 * Запуск рассылки админом
 */
@Slf4j
@Component
public class SendMessageToUsersHandler extends StatefulCommandHandler<State, SendMessageToUserRequest> {

    public SendMessageToUsersHandler() {
        super(State.STARTED, SendMessageToUserRequest.class);
    }

    @Override
    public String getCommand() {
        return "Запустить рассылку";
    }

    @Override
    protected List<Role> getApplicableRoles() {
        return List.of(Role.ADMIN);
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.TEXT_INPUT, this::renderAskText);

        addTransition(State.TEXT_INPUT, Action.ANY_STRING, State.WAITING_FOR_CONFIRMATION,
                this::processMessage, this::renderApproveEdit);

        addTransition(State.WAITING_FOR_CONFIRMATION, Action.CALLBACK_TRUE, State.TEXT_INPUT,
                this::renderAskCorrectedText);

        addTerminalTransition(State.WAITING_FOR_CONFIRMATION, Action.CALLBACK_FALSE, State.FINISH,
                this::processFetchRecipients, this::renderBroadcastMessages);
    }

    private List<PartialBotApiMethod<?>> renderAskText(StepContext<State, SendMessageToUserRequest> ctx) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), "Введите текст рассылки");
    }

    private void processMessage(StepContext<State, SendMessageToUserRequest> ctx) {
        ctx.getMemory().setMessage(ctx.getUpdate().getMessage().getText());
    }

    private List<PartialBotApiMethod<?>> renderApproveEdit(StepContext<State, SendMessageToUserRequest> ctx) {
        return getApproveKeyBoardMessage(ctx.getUpdate(), "Редактировать сообщение?");
    }

    private List<PartialBotApiMethod<?>> renderAskCorrectedText(StepContext<State, SendMessageToUserRequest> ctx) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), "Введите исправленный текст рассылки");
    }

    private void processFetchRecipients(StepContext<State, SendMessageToUserRequest> ctx) {
        GetAllUsersByRoleAndSourceResponse response = client.getUsersIdByRoleAndSource(
                TelegramUpdateUtils.getChatId(ctx.getUpdate()), Role.USER, "telegram");
        ctx.setResult(response.getUserIds());
    }

    @SuppressWarnings("unchecked")
    private List<PartialBotApiMethod<?>> renderBroadcastMessages(StepContext<State, SendMessageToUserRequest> ctx) {
        List<String> userIds = (List<String>) ctx.getResult();
        List<PartialBotApiMethod<?>> messages = new ArrayList<>();

        for (String user : userIds) {
            try {
                messages.addAll(getPlainSendMessage(Long.parseLong(user), ctx.getMemory().getMessage()));
            } catch (Exception exception) {
                log.error("Ошибка подготовки сообщения для получателя {}", user, exception);
            }
        }
        messages.addAll(getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), "Рассылка завершена"));
        return messages;
    }
}
