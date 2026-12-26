package ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.ClientAllScheduleResponse;
import ru.nesterov.bot.dto.GetClientScheduleRequest;
import ru.nesterov.bot.dto.GetClientScheduleResponse;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Получение информации о расписании указанного клиента
 */
@Component
public class GetClientScheduleCommandHandler extends StatefulCommandHandler<State, GetClientScheduleRequest> {

    private static final String ENTER_FIRST_DATE = "Введите первую дату";
    private static final String ENTER_SECOND_DATE = "Введите вторую дату";
    private final InlineCalendarBuilder inlineCalendarBuilder;

    public GetClientScheduleCommandHandler(InlineCalendarBuilder inlineCalendarBuilder) {
        super(State.STARTED, GetClientScheduleRequest.class);
        this.inlineCalendarBuilder = inlineCalendarBuilder;
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.SELECT_CLIENT, this::renderSelectClient);

        addTransition(State.SELECT_CLIENT, Action.ANY_CALLBACK_INPUT, State.SELECT_FIRST_DATE,
                this::processClientAndMonth, this::renderFirstDateCalendar);

        addTransition(State.SELECT_FIRST_DATE, Action.CALLBACK_DATE, State.SELECT_SECOND_DATE,
                this::processFirstDate, this::renderSecondDateCalendar);

        addCalendarNavigation(State.SELECT_FIRST_DATE);
        addCalendarNavigation(State.SELECT_SECOND_DATE);

        addTerminalTransition(State.SELECT_SECOND_DATE, Action.CALLBACK_DATE, State.FINISH,
                this::processSchedule, this::renderSchedule);
    }

    private List<PartialBotApiMethod<?>> renderSelectClient(StepContext<State, GetClientScheduleRequest> ctx) {
        return getClientNamesKeyboard(ctx.getUpdate(), "Выберите клиента, для которого хотите получить расписание:");
    }

    private void processClientAndMonth(StepContext<State, GetClientScheduleRequest> ctx) {
        if (ctx.getMemory().getClientName() == null) {
            ctx.getMemory().setClientName(callbackValue(ctx));
        }
        ctx.getMemory().setDisplayedMonth(LocalDate.now().withDayOfMonth(1));
    }

    private List<PartialBotApiMethod<?>> renderFirstDateCalendar(StepContext<State, GetClientScheduleRequest> ctx) {
        return renderCalendar(ctx, ENTER_FIRST_DATE, ctx.getMemory().getDisplayedMonth());
    }

    private void processFirstDate(StepContext<State, GetClientScheduleRequest> ctx) {
        ctx.getMemory().setFirstDate(LocalDate.parse(callbackValue(ctx)));
    }

    private List<PartialBotApiMethod<?>> renderSecondDateCalendar(StepContext<State, GetClientScheduleRequest> ctx) {
        return renderCalendar(ctx, ENTER_SECOND_DATE, ctx.getMemory().getFirstDate());
    }

    private void addCalendarNavigation(State state) {
        addTransition(state, Action.CALLBACK_PREV, state, this::processPrevMonth, this::renderMonthSwitch);
        addTransition(state, Action.CALLBACK_NEXT, state, this::processNextMonth, this::renderMonthSwitch);
        addTransition(state, Action.CALLBACK_TODAY, state, this::processCurrentMonth, this::renderMonthSwitch);
    }

    private void processPrevMonth(StepContext<State, GetClientScheduleRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(ctx.getMemory().getDisplayedMonth().minusMonths(1));
    }

    private void processNextMonth(StepContext<State, GetClientScheduleRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(ctx.getMemory().getDisplayedMonth().plusMonths(1));
    }

    private void processCurrentMonth(StepContext<State, GetClientScheduleRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(LocalDate.now().withDayOfMonth(1));
    }

    private void processSchedule(StepContext<State, GetClientScheduleRequest> ctx) {
        GetClientScheduleRequest memory = ctx.getMemory();
        memory.setSecondDate(LocalDate.parse(callbackValue(ctx)).plusDays(1));
        ctx.setResult(client.getClientSchedule(
                TelegramUpdateUtils.getUserId(ctx.getUpdate()),
                memory.getClientName(),
                memory.getFirstDate().atStartOfDay(),
                memory.getSecondDate().atStartOfDay()));
    }

    private List<PartialBotApiMethod<?>> renderSchedule(StepContext<State, GetClientScheduleRequest> ctx) {
        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                formatClientSchedule((ClientAllScheduleResponse) ctx.getResult()), null);
    }

    private List<PartialBotApiMethod<?>> renderMonthSwitch(StepContext<State, GetClientScheduleRequest> ctx) {
        String calendarMessage = "";
        if (ctx.getMemory().getFirstDate() == null) {
            calendarMessage = ENTER_FIRST_DATE;
        } else if (ctx.getMemory().getSecondDate() == null) {
            calendarMessage = ENTER_SECOND_DATE;
        }
        return renderCalendar(ctx, calendarMessage, ctx.getMemory().getDisplayedMonth().withDayOfMonth(1));
    }

    private List<PartialBotApiMethod<?>> renderCalendar(StepContext<State, GetClientScheduleRequest> ctx, String text, LocalDate date) {
        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                text,
                inlineCalendarBuilder.createCalendarMarkup(date, getCommand(), buttonCallbackService));
    }

    private String callbackValue(StepContext<State, GetClientScheduleRequest> ctx) {
        ButtonCallback buttonCallback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        return buttonCallback.getValue();
    }

    private String formatClientSchedule(ClientAllScheduleResponse response) {
        DateTimeFormatter dateFormatter = DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.forLanguageTag("ru"));
        DateTimeFormatter timeFormatter = DateTimeFormatter.ofPattern("HH:mm", Locale.forLanguageTag("ru"));

        String clientName = response.getClientName() != null ? response.getClientName() : "Клиент";
        List<GetClientScheduleResponse> events = response.getEvents();

        if (events == null || events.isEmpty()) {
            return String.format("%s\n\n 📅 Встречи не запланированы", clientName);
        }

        String eventsInfo = events.stream()
                .map(schedule -> {
                    String startDate = schedule.getEventStart().format(dateFormatter);
                    String startTime = schedule.getEventStart().format(timeFormatter);
                    String endTime = schedule.getEventEnd().format(timeFormatter);
                    String requiresShiftInfo = schedule.isRequiresShift() ? "\n⚠️ Требуется перенос" : "";

                    return String.format("📅 Дата: %s\n⏰ Время: %s - %s%s", startDate, startTime, endTime, requiresShiftInfo);
                })
                .collect(Collectors.joining("\n\n"));
        return String.format("%s\n\n%s", clientName, eventsInfo);
    }

    @Override
    public int getOrder() {
        return 6;
    }

    @Override
    public String getCommand() {
        return "Узнать расписание клиента";
    }
}
