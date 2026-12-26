package ru.nesterov.bot.handlers.implementation.invocable.stateful.getMonthStatistics;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.text.NumberFormat;
import java.time.Month;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;
import java.util.Locale;

/**
 * Получение месячного отчета для выбранного месяца
 */
@Component
public class GetMonthStatisticsCommandHandler extends StatefulCommandHandler<State, MonthRequest> {

    private static final Calendar CALENDAR = Calendar.getInstance();
    private static final String MARK_SYMBOL = "⭐";

    public GetMonthStatisticsCommandHandler() {
        super(State.STARTED, MonthRequest.class);
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.SELECT_MONTH, this::renderMonthKeyboard);
        addTerminalTransition(State.SELECT_MONTH, Action.ANY_CALLBACK_INPUT, State.FINISH,
                this::processMonthStatistics, this::renderMonthStatistics);
    }

    private List<PartialBotApiMethod<?>> renderMonthKeyboard(StepContext<State, MonthRequest> ctx) {
        List<InlineKeyboardButton> buttons = new ArrayList<>();
        for (Month month : Month.values()) {
            buttons.add(buildButton(getLocalizedMonthAndMarkCurrent(month), month.name(), getCommand()));
        }
        InlineKeyboardMarkup keyboardMarkup = new InlineKeyboardMarkup();
        keyboardMarkup.setKeyboard(splitList(buttons));
        return getReplyKeyboard(TelegramUpdateUtils.getChatId(ctx.getUpdate()), "Выберите месяц для анализа дохода:", keyboardMarkup);
    }

    private void processMonthStatistics(StepContext<State, MonthRequest> ctx) {
        ButtonCallback callback = buttonCallbackService.buildButtonCallback(ctx.getUpdate().getCallbackQuery().getData());
        ctx.getMemory().setMonth(callback.getValue());
        long userId = ctx.getUpdate().getCallbackQuery().getFrom().getId();
        ctx.setResult(client.getIncomeAnalysisForMonth(userId, callback.getValue()));
    }

    private List<PartialBotApiMethod<?>> renderMonthStatistics(StepContext<State, MonthRequest> ctx) {
        return editMessage(
                TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                TelegramUpdateUtils.getMessageId(ctx.getUpdate()),
                formatIncomeReport((GetIncomeAnalysisForMonthResponse) ctx.getResult()),
                null
        );
    }

    private static String formatIncomeReport(GetIncomeAnalysisForMonthResponse response) {
        NumberFormat currencyFormat = NumberFormat.getNumberInstance(new Locale("ru", "RU"));
        currencyFormat.setMinimumFractionDigits(0);
        currencyFormat.setMaximumFractionDigits(0);

        return String.format(
                "📊 *Анализ доходов за месяц*\n\n" +
                        "%-22s %10s ₽\n" +
                        "%-22s %10s ₽\n" +
                        "-----------------------------\n" +
                        "%-22s %10s ₽\n" +
                        "-----------------------------\n" +
                        "%-22s %10s ₽\n" +
                        "%-22s %10s ₽",
                "Фактический доход:", currencyFormat.format(response.getActualIncome()),
                "Ожидаемый доход:", currencyFormat.format(response.getExpectedIncome()),
                "Потенциальный доход:", currencyFormat.format(response.getPotentialIncome()),
                "Потерянный доход:", currencyFormat.format(response.getLostIncome()),
                "Из них из-за праздников потеряно:", currencyFormat.format(response.getLostIncomeDueToHoliday())
        );
    }

    private String getLocalizedMonthAndMarkCurrent(Month month) {
        final int monthNumber = CALENDAR.get(Calendar.MONTH) + 1;
        String localizedMonth = month.getDisplayName(TextStyle.FULL_STANDALONE, Locale.of("ru"));
        return month.getValue() == monthNumber ? MARK_SYMBOL + " " + localizedMonth : localizedMonth;
    }

    private <T> List<List<T>> splitList(List<T> list) {
        List<List<T>> lists = new ArrayList<>();
        for (int i = 0; i < list.size(); i += 3) {
            lists.add(list.subList(i, Math.min(list.size(), i + 3)));
        }
        return lists;
    }

    @Override
    public String getCommand() {
        return "Узнать доход";
    }

    @Override
    public int getOrder() {
        return 1;
    }
}
