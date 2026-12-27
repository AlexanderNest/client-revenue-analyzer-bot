package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.GetPdfReport.GetPdfReportHandler;

import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GetPdfReportRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Сформировать PDF-отчет";

    @Autowired
    private GetPdfReportHandler handler;

    private void stubClients() {
        GetActiveClientResponse c = new GetActiveClientResponse();
        c.setName("Клиент А");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(c));
    }

    @Test
    void emptyClientListShowsMessage() {
        when(client.getActiveClients(anyLong())).thenReturn(List.of());
        assertChatAndText(singleSend(dispatch(text(COMMAND))), "Нет доступных клиентов");
    }

    @Test
    void fullPdfScenarioPassesPlusOneDayAndReturnsEditedMessageAndDocument() {
        stubClients();
        InputStream pdf = new ByteArrayInputStream("%PDF".getBytes());
        when(client.getClientPdfReportInputStream(anyLong(), anyString(), any(), any())).thenReturn(pdf);

        SendMessage select = singleSend(dispatch(text(COMMAND)));
        assertEquals("Выберите клиента, для которого хотите получить PDF-отчет:", select.getText());
        assertKeyboardRows(select, "Клиент А");

        EditMessageText cal1 = singleEdit(dispatch(callback(buttonByText(select.getReplyMarkup(), "Клиент А"))));
        assertEquals("Введите первую дату", cal1.getText());
        assertTrue(hasButtonWithCallbackValue(cal1.getReplyMarkup(), "Prev"));
        assertTrue(hasButtonWithCallbackValue(cal1.getReplyMarkup(), "Next"));
        assertTrue(hasButtonWithCallbackValue(cal1.getReplyMarkup(), "Today"));

        LocalDate firstDate = LocalDate.now().withDayOfMonth(10);
        LocalDate secondDate = firstDate.plusDays(4);
        EditMessageText cal2 = singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), firstDate.toString()))));
        assertEquals("Введите вторую дату", cal2.getText());

        List<PartialBotApiMethod<?>> result = dispatch(callback(callbackDataForValue(cal2.getReplyMarkup(), secondDate.toString())));
        EditMessageText edit = singleEdit(result);
        assertEquals("PDF-отчет отправлен", edit.getText());
        assertNull(edit.getReplyMarkup());

        SendDocument doc = singleDocument(result);
        assertEquals(String.valueOf(chatId), doc.getChatId());
        assertSame(pdf, doc.getDocument().getNewMediaStream());
        String name = doc.getDocument().getMediaName();
        assertTrue(name.startsWith("report_Клиент А_"), name);
        assertTrue(name.endsWith(".pdf"), name);

        verify(client).getClientPdfReportInputStream(
                userId, "Клиент А", firstDate.atStartOfDay(), secondDate.plusDays(1).atStartOfDay());
    }

    @Test
    void calendarNavigationPrevNextTodayWorksOnBothDateSteps() {
        stubClients();
        SendMessage select = singleSend(dispatch(text(COMMAND)));
        EditMessageText cal1 = singleEdit(dispatch(callback(buttonByText(select.getReplyMarkup(), "Клиент А"))));

        LocalDate monthStart = LocalDate.now().withDayOfMonth(1);
        String afterNext = headerText(singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), "Next")))).getReplyMarkup());
        assertTrue(afterNext.contains(String.valueOf(monthStart.plusMonths(1).getYear())));

        EditMessageText prevCal = singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), "Prev"))));
        assertTrue(headerText(prevCal.getReplyMarkup()).contains(monthStart.getMonth().getDisplayName(java.time.format.TextStyle.FULL_STANDALONE, new java.util.Locale("ru")).toUpperCase()));

        // Today возвращает к текущему месяцу
        dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), "Next")));
        EditMessageText todayCal = singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), "Today"))));
        assertEquals("Введите первую дату", todayCal.getText());

        // На шаге второй даты навигация сохраняет подсказку «Введите вторую дату»
        LocalDate firstDate = LocalDate.now().withDayOfMonth(15);
        singleEdit(dispatch(callback(callbackDataForValue(todayCal.getReplyMarkup(), firstDate.toString()))));
        EditMessageText secondNav = singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), "Prev"))));
        assertEquals("Введите вторую дату", secondNav.getText());
    }

    @Test
    void secondDateEarlierThanFirstReturnsErrorWithoutCallingBackend() {
        stubClients();
        LocalDate firstDate = LocalDate.now().withDayOfMonth(10);
        SendMessage select = singleSend(dispatch(text(COMMAND)));
        EditMessageText cal1 = singleEdit(dispatch(callback(buttonByText(select.getReplyMarkup(), "Клиент А"))));
        EditMessageText cal2 = singleEdit(dispatch(callback(callbackDataForValue(cal1.getReplyMarkup(), firstDate.toString()))));

        List<PartialBotApiMethod<?>> result = dispatch(callback(callbackDataForValue(cal2.getReplyMarkup(), firstDate.minusDays(1).toString())));
        assertTrue(singleSend(result).getText().startsWith("Вторая дата не может быть раньше первой"));
        verify(client, never()).getClientPdfReportInputStream(anyLong(), anyString(), any(), any());
    }

    private String callbackDataForValue(ReplyKeyboard markup, String value) {
        return flatButtons(markup).stream()
                .filter(b -> value.equals(extractCallback(b).getValue()))
                .map(InlineKeyboardButton::getCallbackData)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Кнопка со значением " + value + " не найдена"));
    }

    private boolean hasButtonWithCallbackValue(ReplyKeyboard markup, String value) {
        return flatButtons(markup).stream().anyMatch(b -> value.equals(extractCallback(b).getValue()));
    }

    private String headerText(ReplyKeyboard markup) {
        return rows(markup).get(0).get(1).getText();
    }
}
