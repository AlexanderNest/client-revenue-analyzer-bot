package ru.nesterov.bot.handlers.regression;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.nesterov.bot.handlers.abstractions.InvocableCommandHandler;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.GetPdfReport.GetPdfReportHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient.CreateClientHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.DeleteClientHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getClientStatisticHandler.GetClientStatisticHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getMonthStatistics.GetMonthStatisticsCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.GetClientScheduleCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.InlineCalendarBuilder;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getYearBusynessStatistics.GetYearBusynessStatisticsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.makeEventsBackupHandler.MakeEventsBackupHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientHandler;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.handlers.service.StatefulSessionService;
import ru.nesterov.bot.statemachine.ActionService;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

class StatefulGroupMenuLaunchTest {
    private final StatefulSessionService sessionService = new StatefulSessionService();
    private final ActionService actionService = new ActionService();

    @Test
    void groupMenuButtonsLaunchStatefulScenariosWithoutActiveSession() throws Exception {
        InlineCalendarBuilder calendarBuilder = mock(InlineCalendarBuilder.class);
        List<StatefulCommandHandler<?, ?>> handlers = List.of(
                new GetMonthStatisticsCommandHandler(),
                new GetYearBusynessStatisticsHandler(),
                new MakeEventsBackupHandler(),
                new CreateClientHandler(),
                new DeleteClientHandler(),
                new UpdateClientHandler(),
                new GetPdfReportHandler(calendarBuilder),
                new GetClientStatisticHandler(),
                new GetClientScheduleCommandHandler(calendarBuilder)
        );

        List<InvocableCommandHandler> invocables = handlers.stream()
                .map(h -> (InvocableCommandHandler) h).toList();
        ButtonCallbackService callbackService = new ButtonCallbackService(invocables);
        inject(handlers, actionService, sessionService, callbackService);
        injectFields(actionService, "buttonCallbackService", callbackService);
        ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient client =
                mock(ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient.class);
        org.mockito.Mockito.when(client.getActiveClients(org.mockito.ArgumentMatchers.anyLong()))
                .thenReturn(List.of());
        for (Object h : handlers) {
            injectFields(h, "client", client);
        }

        for (StatefulCommandHandler<?, ?> handler : handlers) {
            sessionService.clear();
            String groupName = "Тестовая группа";
            String groupCallback = firstButtonData(handler.getOneColumnInlineKeyboard(
                    List.of(handler.getCommand()), messageUpdate(groupName), groupName));

            List<PartialBotApiMethod<?>> response = handler.handle(callbackUpdate(groupCallback));

            assertFalse(sessionService.getSession(1L).isEmpty(),
                    handler.getCommand() + ": сессия должна быть создана после клика по кнопке меню");
            for (PartialBotApiMethod<?> method : response) {
                if (method instanceof org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery acq) {
                    assertFalse(STALE.equals(acq.getText()), handler.getCommand() + ": вернулась ошибка устаревшей кнопки");
                }
            }
        }
    }

    @Test
    void genuineStaleSessionCallbackIsStillRejected() throws Exception {
        StatefulCommandHandler<?, ?> handler = new MakeEventsBackupHandler();
        ButtonCallbackService callbackService = new ButtonCallbackService(List.of(handler));
        inject(List.of(handler), actionService, sessionService, callbackService);
        injectFields(handler, "client", mock(ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient.class));
        injectFields(actionService, "buttonCallbackService", callbackService);

        handler.handle(messageUpdate(handler.getCommand()));
        String firstKeyboardCallback = firstButtonData(handler.handle(messageUpdate(handler.getCommand())));

        sessionService.removeSession(1L);
        List<PartialBotApiMethod<?>> response = handler.handle(callbackUpdate(firstKeyboardCallback));
        assertEquals(1, response.size());
        assertTrue(response.get(0) instanceof org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery);
    }

    private static final String STALE = "Кнопка устарела. Запустите команду заново";

    private String firstButtonData(List<PartialBotApiMethod<?>> methods) {
        for (PartialBotApiMethod<?> method : methods) {
            SendMessage sm = assertInstanceOf(SendMessage.class, method);
            InlineKeyboardMarkup kb = (InlineKeyboardMarkup) sm.getReplyMarkup();
            return kb.getKeyboard().get(0).get(0).getCallbackData();
        }
        throw new IllegalStateException("No keyboard message");
    }

    private void inject(List<StatefulCommandHandler<?, ?>> handlers, ActionService actionService,
                        StatefulSessionService sessionService, ButtonCallbackService callbackService) throws Exception {
        for (Object target : handlers) {
            injectFields(target, "actionService", actionService);
            injectFields(target, "sessionService", sessionService);
            injectFields(target, "buttonCallbackService", callbackService);
            injectFields(target, "objectMapper", new ObjectMapper());
        }
    }

    private void injectFields(Object target, String name, Object value) throws Exception {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field f = c.getDeclaredField(name);
                f.setAccessible(true);
                f.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
            }
        }
    }

    private Update messageUpdate(String text) {
        Chat chat = new Chat(); chat.setId(1L);
        User user = new User(); user.setId(1L);
        Message m = new Message(); m.setText(text); m.setChat(chat); m.setFrom(user); m.setMessageId(10);
        Update u = new Update(); u.setMessage(m);
        return u;
    }

    private Update callbackUpdate(String data) {
        Chat chat = new Chat(); chat.setId(1L);
        User user = new User(); user.setId(1L);
        Message m = new Message(); m.setChat(chat); m.setMessageId(10);
        CallbackQuery q = new CallbackQuery(); q.setData(data); q.setMessage(m); q.setFrom(user); q.setId("q1");
        Update u = new Update(); u.setCallbackQuery(q);
        return u;
    }
}
