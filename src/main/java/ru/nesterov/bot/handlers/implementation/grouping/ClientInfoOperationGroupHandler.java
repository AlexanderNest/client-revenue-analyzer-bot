package ru.nesterov.bot.handlers.implementation.grouping;

import org.springframework.stereotype.Component;
import ru.nesterov.bot.handlers.abstractions.GroupingCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.AiAnalyzerHandler;
import ru.nesterov.bot.handlers.implementation.invocable.GetActiveClientsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.GetPdfReport.GetPdfReportHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getClientStatisticHandler.GetClientStatisticHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.GetClientScheduleCommandHandler;

import java.util.List;

@Component
public class ClientInfoOperationGroupHandler extends GroupingCommandHandler {
    protected ClientInfoOperationGroupHandler(AiAnalyzerHandler aiAnalyzerHandler,
                                              GetActiveClientsHandler getActiveClientsHandler,
                                              GetClientStatisticHandler getClientStatisticHandler,
                                              GetClientScheduleCommandHandler getClientScheduleCommandHandler,
                                              GetPdfReportHandler getPdfReportHandler) {
        super(List.of(
                        aiAnalyzerHandler,
                        getActiveClientsHandler,
                        getClientStatisticHandler,
                        getClientScheduleCommandHandler,
                        getPdfReportHandler
                )
        );
    }

    @Override
    public String getCommand() {
        return "Информация о клиентах";
    }

    @Override
    public String getDescription() {
        return "Статистика клиентов и информация о них";
    }

    @Override
    public int getOrder() {
        return 10;
    }
}
