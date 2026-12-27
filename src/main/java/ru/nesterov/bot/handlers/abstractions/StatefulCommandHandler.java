package ru.nesterov.bot.handlers.abstractions;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.exception.UserFriendlyException;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.service.StatefulSessionService;
import ru.nesterov.bot.session.StatefulSession;
import ru.nesterov.bot.statemachine.ActionService;
import ru.nesterov.bot.statemachine.StateMachine;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.statemachine.dto.TransitionDefinition;
import ru.nesterov.bot.statemachine.dto.TransitionProcessor;
import ru.nesterov.bot.statemachine.dto.TransitionRenderer;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;
import java.util.Objects;

@Slf4j
public abstract class StatefulCommandHandler<STATE extends Enum<STATE>, MEMORY> extends InvocableCommandHandler {
    protected static final String GENERIC_ERROR_MESSAGE = "Возникла ошибка. Обратитесь к разработчику";
    protected static final String STALE_CALLBACK_MESSAGE = "Кнопка устарела. Запустите команду заново";

    @Autowired
    protected ActionService actionService;
    @Autowired
    protected StatefulSessionService sessionService;

    private final STATE initialState;
    private final Class<MEMORY> memoryType;
    private final StateMachine<STATE, MEMORY> stateMachine;

    private volatile boolean transitionsInitialized = false;

    /**
     * @param initialState начальное состояние диалога, в котором пользователь вводит данные на первом шаге
     * @param memoryType   класс объекта памяти диалога, в котором хранятся данные между шагами
     */
    public StatefulCommandHandler(STATE initialState, Class<MEMORY> memoryType) {
        this.initialState = initialState;
        this.memoryType = memoryType;
        this.stateMachine = new StateMachine<>(initialState);
    }

    /**
     * Регистрирует переходы диалога через {@link #addTransition} и {@link #addTerminalTransition}.
     * Вызывается один раз автоматически перед первым использованием обработчика.
     */
    protected abstract void initTransitions();

    /**
     * Обычный переход: обновляет память/контекст через processor и отрисовывает ответ через renderer,
     * сессия пользователя сохраняется для следующего шага.
     */
    protected void addTransition(STATE from, Action action, STATE to,
                                 TransitionProcessor<STATE, MEMORY> processor,
                                 TransitionRenderer<STATE, MEMORY> renderer) {
        stateMachine.addTransition(from, action, to, processor, renderer, false);
    }

    /**
     * Обычный переход без изменения памяти: сразу отрисовывает ответ через renderer, сессия сохраняется.
     */
    protected void addTransition(STATE from, Action action, STATE to,
                                 TransitionRenderer<STATE, MEMORY> renderer) {
        stateMachine.addTransition(from, action, to, null, renderer, false);
    }

    /**
     * Завершающий переход с renderer: показывает финальный ответ и сразу завершает сессию.
     */
    protected void addTerminalTransition(STATE from, Action action, STATE to,
                                         TransitionRenderer<STATE, MEMORY> renderer) {
        stateMachine.addTransition(from, action, to, null, renderer, true);
    }

    /**
     * Завершающий переход с processor и renderer: выполняет финальную операцию (например, вызов backend),
     * показывает результат и завершает сессию. При ошибке сессия также сбрасывается.
     */
    protected void addTerminalTransition(STATE from, Action action, STATE to,
                                         TransitionProcessor<STATE, MEMORY> processor,
                                         TransitionRenderer<STATE, MEMORY> renderer) {
        stateMachine.addTransition(from, action, to, processor, renderer, true);
    }

    private void ensureTransitionsInitialized() {
        if (!transitionsInitialized) {
            synchronized (this) {
                if (!transitionsInitialized) {
                    initTransitions();
                    transitionsInitialized = true;
                }
            }
        }
    }

    public STATE getInitialState() {
        return initialState;
    }

    public MEMORY createMemory() {
        try {
            return memoryType.getDeclaredConstructor().newInstance();
        } catch (Exception e) {
            throw new IllegalStateException("Не удалось создать объект памяти " + memoryType.getName(), e);
        }
    }

    public StateMachine<STATE, MEMORY> getStateMachineDefinition() {
        ensureTransitionsInitialized();
        return stateMachine;
    }

    public void resetState(long chatId) {
        sessionService.reset(chatId);
    }

    @Override
    public List<PartialBotApiMethod<?>> handle(Update update) {
        ensureTransitionsInitialized();
        long chatId = TelegramUpdateUtils.getChatId(update);

        StatefulSession<STATE, MEMORY> session;
        if (update.getCallbackQuery() != null) {
            StatefulSession<STATE, MEMORY> active = typedSession(sessionService.getSession(chatId).orElse(null));
            ButtonCallback callback = buttonCallbackService.buildButtonCallback(update.getCallbackQuery().getData());
            boolean isLaunchCallback = callback.getSessionId() == null && getCommand().equals(callback.getValue());

            if (isLaunchCallback) {
                session = sessionService.createSession(chatId, this);
            } else {
                if (active == null || active.getHandler() != this
                        || !getCommand().equals(callback.getCommand())
                        || !Objects.equals(active.getSessionId(), callback.getSessionId())) {
                    return List.of(getCallbackQuery(update, STALE_CALLBACK_MESSAGE));
                }
                session = active;
            }
        } else {
            String text = update.getMessage() != null ? update.getMessage().getText() : null;
            StatefulSession<?, ?> existing = sessionService.getSession(chatId).orElse(null);
            boolean isNewCommand = getCommand().equals(text);
            if (isNewCommand || existing == null || existing.getHandler() != this) {
                session = sessionService.createSession(chatId, this);
            } else {
                session = typedSession(existing);
            }
        }

        try {
            STATE currentState = session.getCurrentState();
            List<Action> expectedActions = stateMachine.getExpectedActions(currentState);
            Action action = actionService.defineTheAction(getCommand(), update, expectedActions);

            TransitionDefinition<STATE, MEMORY> transition = stateMachine.getTransition(currentState, action);
            if (transition == null) {
                throw new IllegalStateException(
                        "Не найден переход из состояния '%s' по действию '%s'".formatted(currentState, action));
            }

            StepContext<STATE, MEMORY> context =
                    new StepContext<>(update, session.getMemory(), currentState, transition.getNextState());

            if (transition.getProcessor() != null) {
                transition.getProcessor().process(context);
            }

            session.setCurrentState(transition.getNextState());

            List<PartialBotApiMethod<?>> response = transition.getRenderer() != null
                    ? transition.getRenderer().render(context)
                    : List.of();

            attachSessionIdToKeyboards(response, session.getSessionId());

            if (transition.isTerminal()) {
                sessionService.removeSession(chatId);
            }
            return response;
        } catch (UserFriendlyException ex) {
            sessionService.removeSession(chatId);
            return getPlainSendMessage(chatId, ex.getMessage());
        } catch (Exception ex) {
            log.error("Ошибка во время выполнения шага stateful-сценария {}", getClass().getSimpleName(), ex);
            sessionService.removeSession(chatId);
            return getPlainSendMessage(chatId, GENERIC_ERROR_MESSAGE);
        }
    }

    @SuppressWarnings("unchecked")
    private StatefulSession<STATE, MEMORY> typedSession(Object session) {
        return (StatefulSession<STATE, MEMORY>) session;
    }

    private void attachSessionIdToKeyboards(List<PartialBotApiMethod<?>> response, String sessionId) {
        for (PartialBotApiMethod<?> method : response) {
            ReplyKeyboard markup = null;
            if (method instanceof SendMessage sendMessage) {
                markup = sendMessage.getReplyMarkup();
            } else if (method instanceof EditMessageText editMessageText) {
                markup = editMessageText.getReplyMarkup();
            }

            if (markup instanceof InlineKeyboardMarkup inlineKeyboard) {
                for (List<InlineKeyboardButton> row : inlineKeyboard.getKeyboard()) {
                    for (InlineKeyboardButton button : row) {
                        String data = button.getCallbackData();
                        if (data == null || "ignore".equals(data)) {
                            continue;
                        }
                        ButtonCallback callback = buttonCallbackService.buildButtonCallback(data);
                        if (callback.getCommand() != null) {
                            callback.setSessionId(sessionId);
                            button.setCallbackData(buttonCallbackService.getTelegramButtonCallbackString(callback));
                        }
                    }
                }
            }
        }
    }
}
