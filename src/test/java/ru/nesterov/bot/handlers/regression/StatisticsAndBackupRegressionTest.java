package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.dto.GetClientStatisticResponse;
import ru.nesterov.bot.dto.GetIncomeAnalysisForMonthResponse;
import ru.nesterov.bot.dto.GetYearBusynessStatisticsResponse;
import ru.nesterov.bot.dto.MakeEventsBackupResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getClientStatisticHandler.GetClientStatisticHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getMonthStatistics.GetMonthStatisticsCommandHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getYearBusynessStatistics.GetYearBusynessStatisticsHandler;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.makeEventsBackupHandler.MakeEventsBackupHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;

import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class StatisticsAndBackupRegressionTest extends StatefulRegressionBaseTest {
    @Autowired
    private GetMonthStatisticsCommandHandler monthHandler;
    @Autowired
    private GetYearBusynessStatisticsHandler yearHandler;
    @Autowired
    private GetClientStatisticHandler clientStatisticHandler;
    @Autowired
    private MakeEventsBackupHandler backupHandler;

    @Test
    void monthStatisticsShowsTwelveMonthsAndEditsWithSelectedMonthReport() {
        GetIncomeAnalysisForMonthResponse response = new GetIncomeAnalysisForMonthResponse();
        response.setActualIncome(1000);
        response.setExpectedIncome(2000);
        response.setPotentialIncome(3000);
        response.setLostIncome(500);
        response.setLostIncomeDueToHoliday(100);
        when(client.getIncomeAnalysisForMonth(userId, "MARCH")).thenReturn(response);

        SendMessage keyboardMsg = singleSend(dispatch(text(monthHandler.getCommand())));
        assertChatAndText(keyboardMsg, "Выберите месяц для анализа дохода:");
        assertEquals(4, rows(keyboardMsg.getReplyMarkup()).size());
        assertEquals(3, rows(keyboardMsg.getReplyMarkup()).get(0).size());

        var marchButton = buttonByText(keyboardMsg.getReplyMarkup(), "март");
        assertEquals("MARCH", extractCallback(marchButton).getValue());
        // Проверяем что кнопка месяца содержит JSON или короткий callback с командой обработчика
        ButtonCallback cb = extractCallback(marchButton);
        assertEquals(monthHandler.getCommand(), cb.getCommand());

        List<PartialBotApiMethod<?>> result = dispatch(callback(marchButton));
        EditMessageText edit = singleEdit(result);
        assertEquals(String.valueOf(chatId), String.valueOf(edit.getChatId()));
        assertEquals(100, edit.getMessageId());
        assertNull(edit.getReplyMarkup());
        assertEquals("📊 *Анализ доходов за месяц*", edit.getText().substring(0, edit.getText().indexOf("\n\n")));
        verify(client).getIncomeAnalysisForMonth(userId, "MARCH");
    }

    @Test
    void yearBusynessCoversValidYearInvalidYearAndFormatting() {
        GetYearBusynessStatisticsResponse response = new GetYearBusynessStatisticsResponse();
        response.setMonths(Map.of("Январь", 12.5));
        response.setDays(Map.of("Понедельник", 4.25));
        when(client.getYearBusynessStatistics(chatId, 2025)).thenReturn(response);

        assertChatAndText(singleSend(dispatch(text(yearHandler.getCommand()))), "Введите год для расчета занятости");
        List<PartialBotApiMethod<?>> ok = dispatch(text("2025"));
        assertEquals("📊 Анализ занятости за год:\n\n" +
                        "🗓️ Занятость по месяцам:\nЯнварь: 12.50 ч.\n\n" +
                        "📅 Занятость по дням недели:\nПонедельник: 4.25 ч.",
                singleSend(ok).getText());

        // Нечисловой год — понятное сообщение без вызова backend на этот ввод
        dispatch(text(yearHandler.getCommand()));
        List<PartialBotApiMethod<?>> bad = dispatch(text("abc"));
        assertChatAndText(singleSend(bad), "Введите корректный год");
        verify(client, never()).getYearBusynessStatistics(anyLong(), eq(2024));

        GetYearBusynessStatisticsResponse empty = new GetYearBusynessStatisticsResponse();
        empty.setMonths(Map.of());
        empty.setDays(Map.of());
        when(client.getYearBusynessStatistics(chatId, 2030)).thenReturn(empty);
        dispatch(text(yearHandler.getCommand()));
        assertChatAndText(singleSend(dispatch(text("2030"))), "📅 Встречи не запланированы");
    }

    @Test
    void clientStatisticHandlesNullAndFullResponseAndEditsMessage() {
        GetActiveClientResponse c = new GetActiveClientResponse();
        c.setName("Тест");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(c));

        when(client.getClientStatistic(userId, "Тест")).thenReturn(null);
        SendMessage select = singleSend(dispatch(text(clientStatisticHandler.getCommand())));
        assertEquals("Выберите клиента, чью статистику хотите узнать:", select.getText());
        List<PartialBotApiMethod<?>> nullRes = dispatch(callback(buttonByText(select.getReplyMarkup(), "Тест")));
        assertChatAndText(singleSend(nullRes), "У пользователя нет встреч");

        GetClientStatisticResponse full = new GetClientStatisticResponse();
        full.setName("Тест");
        full.setId(77);
        full.setPhone("111");
        full.setDescription("desc");
        full.setStartDate(new Date(1704067200000L));
        full.setServiceDuration(6);
        full.setSuccessfulMeetingsHours(20);
        full.setCancelledMeetingsHours(2);
        full.setIncomePerHour(1500);
        full.setSuccessfulEventsCount(10);
        full.setPlannedCancelledEventsCount(1);
        full.setNotPlannedCancelledEventsCount(1);
        full.setTotalIncome(30000);
        when(client.getClientStatistic(userId, "Тест")).thenReturn(full);

        SendMessage select2 = singleSend(dispatch(text(clientStatisticHandler.getCommand())));
        List<PartialBotApiMethod<?>> res = dispatch(callback(buttonByText(select2.getReplyMarkup(), "Тест")));
        EditMessageText edit = singleEdit(res);
        assertNull(edit.getReplyMarkup());
        NumberFormat nf = NumberFormat.getNumberInstance(new Locale("ru", "RU"));
        nf.setMaximumFractionDigits(0);
        assertEquals(true, edit.getText().contains("Имя: Тест"));
        assertEquals(true, edit.getText().contains("Суммарный доход: " + nf.format(30000) + " ₽"));
        assertEquals(true, edit.getText().contains("Продолжительность обучения: 6 месяцев"));
    }

    @Test
    void backupCoversRefusalSuccessAndCooldown() {
        SendMessage q = singleSend(dispatch(text(backupHandler.getCommand())));
        assertChatAndText(q, "Выполнить резервное копирование событий?");
        EditMessageText refused = singleEdit(dispatch(callback(approveButton(q.getReplyMarkup(), false))));
        assertEquals("Вы отказались от выполнения резервного копирования событий", refused.getText());
        verify(client, never()).makeEventsBackup(anyLong());

        LocalDateTime from = LocalDateTime.of(2026, 1, 1, 8, 0);
        LocalDateTime to = LocalDateTime.of(2026, 1, 31, 20, 15);
        when(client.makeEventsBackup(chatId)).thenReturn(MakeEventsBackupResponse.builder()
                .isBackupMade(true).savedEventsCount(42).from(from).to(to).build());

        SendMessage q2 = singleSend(dispatch(text(backupHandler.getCommand())));
        String expectedDate = from.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        String expectedTo = to.format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"));
        EditMessageText made = singleEdit(dispatch(callback(approveButton(q2.getReplyMarkup(), true))));
        assertEquals("Резервная копия событий (42 шт.) в период с " + expectedDate + " по " + expectedTo + " сохранена", made.getText());

        when(client.makeEventsBackup(chatId)).thenReturn(MakeEventsBackupResponse.builder()
                .isBackupMade(false).cooldownMinutes(15).build());
        SendMessage q3 = singleSend(dispatch(text(backupHandler.getCommand())));
        EditMessageText cooldown = singleEdit(dispatch(callback(approveButton(q3.getReplyMarkup(), true))));
        assertEquals("Выполнить резервное копирование событий возможно по прошествии 15 минут(ы)", cooldown.getText());
        assertNotNull(made.getText());
    }
}
