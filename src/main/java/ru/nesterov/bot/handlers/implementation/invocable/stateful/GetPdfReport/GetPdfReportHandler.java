package ru.nesterov.bot.handlers.implementation.invocable.stateful.GetPdfReport;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.exception.UserFriendlyException;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.InlineCalendarBuilder;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.io.InputStream;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

@Component
public class GetPdfReportHandler extends StatefulCommandHandler<State, GetPdfReportRequest> {

    private static final String ENTER_FIRST_DATE = "Введите первую дату";
    private static final String ENTER_SECOND_DATE = "Введите вторую дату";
    private static final DateTimeFormatter DATE_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy");
    private static final DateTimeFormatter FILE_NAME_DATE_FORMATTER = DateTimeFormatter.ofPattern("dd.MM.yyyy_HH-mm");
    private final InlineCalendarBuilder inlineCalendarBuilder;

    public GetPdfReportHandler(InlineCalendarBuilder inlineCalendarBuilder) {
        super(State.STARTED, GetPdfReportRequest.class);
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
                this::processPdfReport, this::renderPdfReport);
    }

    private List<PartialBotApiMethod<?>> renderSelectClient(StepContext<State, GetPdfReportRequest> ctx) {
        return getClientNamesKeyboard(ctx.getUpdate(), "Выберите клиента, для которого хотите получить PDF-отчет:");
    }

    private void processClientAndMonth(StepContext<State, GetPdfReportRequest> ctx) {
        if (ctx.getMemory().getClientName() == null) {
            ctx.getMemory().setClientName(callbackValue(ctx));
        }
        ctx.getMemory().setDisplayedMonth(LocalDate.now().withDayOfMonth(1));
    }

    private List<PartialBotApiMethod<?>> renderFirstDateCalendar(StepContext<State, GetPdfReportRequest> ctx) {
        return renderCalendar(ctx, ENTER_FIRST_DATE, ctx.getMemory().getDisplayedMonth());
    }

    private void processFirstDate(StepContext<State, GetPdfReportRequest> ctx) {
        ctx.getMemory().setFirstDate(LocalDate.parse(callbackValue(ctx)));
    }

    private List<PartialBotApiMethod<?>> renderSecondDateCalendar(StepContext<State, GetPdfReportRequest> ctx) {
        return renderCalendar(ctx, ENTER_SECOND_DATE, ctx.getMemory().getFirstDate());
    }

    private void addCalendarNavigation(State state) {
        addTransition(state, Action.CALLBACK_PREV, state, this::processPrevMonth, this::renderMonthSwitch);
        addTransition(state, Action.CALLBACK_NEXT, state, this::processNextMonth, this::renderMonthSwitch);
        addTransition(state, Action.CALLBACK_TODAY, state, this::processCurrentMonth, this::renderMonthSwitch);
    }

    private void processPrevMonth(StepContext<State, GetPdfReportRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(ctx.getMemory().getDisplayedMonth().minusMonths(1));
    }

    private void processNextMonth(StepContext<State, GetPdfReportRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(ctx.getMemory().getDisplayedMonth().plusMonths(1));
    }

    private void processCurrentMonth(StepContext<State, GetPdfReportRequest> ctx) {
        ctx.getMemory().setDisplayedMonth(LocalDate.now().withDayOfMonth(1));
    }

    @Override
    public String getCommand() {
        return "Сформировать PDF-отчет";
    }

    private void processPdfReport(StepContext<State, GetPdfReportRequest> ctx) {
        GetPdfReportRequest memory = ctx.getMemory();
        LocalDate selectedDate = LocalDate.parse(callbackValue(ctx));
        if (selectedDate.isBefore(memory.getFirstDate())) {
            throw new UserFriendlyException(
                    "Вторая дата не может быть раньше первой (%s). Выберите дату еще раз"
                            .formatted(memory.getFirstDate().format(DATE_FORMATTER)));
        }
        memory.setSecondDate(selectedDate.plusDays(1));

        InputStream stream = client.getClientPdfReportInputStream(
                TelegramUpdateUtils.getUserId(ctx.getUpdate()),
                memory.getClientName(),
                memory.getFirstDate().atStartOfDay(),
                memory.getSecondDate().atStartOfDay());
        ctx.setResult(stream);
    }

    private List<PartialBotApiMethod<?>> renderPdfReport(StepContext<State, GetPdfReportRequest> ctx) {
        GetPdfReportRequest memory = ctx.getMemory();
        long chatId = TelegramUpdateUtils.getChatId(ctx.getUpdate());
        String fileName = "report_%s_%s.pdf".formatted(memory.getClientName(), LocalDateTime.now().format(FILE_NAME_DATE_FORMATTER));

        List<PartialBotApiMethod<?>> messages = new ArrayList<>();
        messages.addAll(editMessage(chatId, TelegramUpdateUtils.getMessageId(ctx.getUpdate()), "PDF-отчет отправлен", null));
        messages.addAll(buildSendDocument(chatId, (InputStream) ctx.getResult(), fileName));
        return messages;
    }

    private List<PartialBotApiMethod<?>> renderMonthSwitch(StepContext<State, GetPdfReportRequest> ctx) {
        String calendarMessage = "";
        if (ctx.getMemory().getFirstDate() == null) {
            calendarMessage = ENTER_FIRST_DATE;
        } else if (ctx.getMemory().getSecondDate() == null) {
            calendarMessage = ENTER_SECOND_DATE;
        }
        return renderCalendar(ctx, calendarMessage, ctx.getMemory().getDisplayedMonth().withDayOfMonth(1));
    }

    private List<PartialBotApiMethod<?>> renderCalendar(StepContext<State, GetPdfReportRequest> ctx, String text, LocalDate date) {
        return editMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                text,
                inlineCalendarBuilder.createCalendarMarkup(date, getCommand(), buttonCallbackService));
    }

    private String callbackValue(StepContext<State, GetPdfReportRequest> ctx) {
        ButtonCallback buttonCallback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        return buttonCallback.getValue();
    }
}
