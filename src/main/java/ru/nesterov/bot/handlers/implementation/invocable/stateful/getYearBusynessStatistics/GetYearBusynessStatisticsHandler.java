package ru.nesterov.bot.handlers.implementation.invocable.stateful.getYearBusynessStatistics;

import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse;
import ru.nesterov.bot.exception.UserFriendlyException;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.statemachine.dto.Action;
import ru.nesterov.bot.statemachine.dto.StepContext;
import ru.nesterov.bot.utils.TelegramUpdateUtils;

import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * Получение годового отчета за указанный год
 */
@Component
public class GetYearBusynessStatisticsHandler extends StatefulCommandHandler<State, ru.nesterov.bot.dto.GetYearBusynessStatisticsRequest> {

    public GetYearBusynessStatisticsHandler() {
        super(State.STARTED, ru.nesterov.bot.dto.GetYearBusynessStatisticsRequest.class);
    }

    @Override
    protected void initTransitions() {
        addTransition(State.STARTED, Action.COMMAND_INPUT, State.WAITING_YEAR_INPUT, this::renderAskYear);
        addTerminalTransition(State.WAITING_YEAR_INPUT, Action.ANY_STRING, State.FINISH,
                this::processYear, this::renderYearStatistics);
    }

    private List<PartialBotApiMethod<?>> renderAskYear(StepContext<State, ru.nesterov.bot.dto.GetYearBusynessStatisticsRequest> ctx) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()), "Введите год для расчета занятости");
    }

    private void processYear(StepContext<State, ru.nesterov.bot.dto.GetYearBusynessStatisticsRequest> ctx) {
        int year;
        try {
            year = Integer.parseInt(ctx.getUpdate().getMessage().getText());
        } catch (NumberFormatException e) {
            throw new UserFriendlyException("Введите корректный год");
        }
        ctx.getMemory().setYear(year);
        ctx.setResult(client.getYearBusynessStatistics(TelegramUpdateUtils.getChatId(ctx.getUpdate()), year));
    }

    private List<PartialBotApiMethod<?>> renderYearStatistics(StepContext<State, ru.nesterov.bot.dto.GetYearBusynessStatisticsRequest> ctx) {
        return getPlainSendMessage(TelegramUpdateUtils.getChatId(ctx.getUpdate()),
                formatYearStatistics((GetYearBusynessStatisticsResponse) ctx.getResult()));
    }

    private String formatYearStatistics(GetYearBusynessStatisticsResponse response) {
        if (response.getMonths().isEmpty()) {
            return "📅 Встречи не запланированы";
        }

        String monthHours = response.getMonths().entrySet().stream()
                .map(monthStatistics -> String.format(Locale.US, "%s: %.2f ч.", monthStatistics.getKey(), monthStatistics.getValue()))
                .collect(Collectors.joining("\n"));

        String dayHours = response.getDays().entrySet().stream()
                .map(dayStatistics -> String.format(Locale.US, "%s: %.2f ч.", dayStatistics.getKey(), dayStatistics.getValue()))
                .collect(Collectors.joining("\n"));

        return "📊 Анализ занятости за год:\n\n" +
                "🗓️ Занятость по месяцам:\n" + monthHours + "\n\n" +
                "📅 Занятость по дням недели:\n" + dayHours;
    }

    @Override
    public String getCommand() {
        return "Анализ занятости за год";
    }
}
