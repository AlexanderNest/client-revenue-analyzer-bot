package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.dto.ClientAllScheduleResponse;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.dto.GetClientScheduleResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.getSchedule.GetClientScheduleCommandHandler;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Locale;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GetClientScheduleRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Узнать расписание клиента";

    @Autowired
    private GetClientScheduleCommandHandler handler;

    @Test
    void scheduleWithEventsFormatsDatesTimesAndShiftFlag() {
        GetActiveClientResponse c = new GetActiveClientResponse();
        c.setName("Игорь");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(c));

        GetClientScheduleResponse event = new GetClientScheduleResponse();
        event.setEventStart(LocalDateTime.of(2026, 5, 12, 14, 30));
        event.setEventEnd(LocalDateTime.of(2026, 5, 12, 15, 30));
        event.setRequiresShift(true);
        ClientAllScheduleResponse response = new ClientAllScheduleResponse();
        response.setClientName("Игорь");
        response.setEvents(List.of(event));
        when(client.getClientSchedule(anyLong(), org.mockito.ArgumentMatchers.eq("Игорь"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(response);

        SendMessage select = singleSend(dispatch(text(COMMAND)));
        assertEquals("Выберите клиента, для которого хотите получить расписание:", select.getText());
        EditMessageText cal1 = singleEdit(dispatch(callback(buttonByText(select.getReplyMarkup(), "Игорь"))));
        assertEquals("Введите первую дату", cal1.getText());

        LocalDate first = LocalDate.now().withDayOfMonth(10);
        LocalDate second = LocalDate.now().withDayOfMonth(12);
        EditMessageText cal2 = singleEdit(dispatch(callback(dataForValue(cal1.getReplyMarkup(), first.toString()))));
        assertEquals("Введите вторую дату", cal2.getText());

        EditMessageText result = singleEdit(dispatch(callback(dataForValue(cal2.getReplyMarkup(), second.toString()))));
        String expectedDate = LocalDateTime.of(2026, 5, 12, 14, 30).format(DateTimeFormatter.ofPattern("dd MMMM yyyy", Locale.forLanguageTag("ru")));
        assertEquals("Игорь\n\n📅 Дата: " + expectedDate + "\n⏰ Время: 14:30 - 15:30\n⚠️ Требуется перенос", result.getText());

        verify(client).getClientSchedule(userId, "Игорь", first.atStartOfDay(), second.plusDays(1).atStartOfDay());
    }

    @Test
    void emptyScheduleReturnsNoMeetingsMessage() {
        GetActiveClientResponse c = new GetActiveClientResponse();
        c.setName("Игорь");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(c));
        ClientAllScheduleResponse response = new ClientAllScheduleResponse();
        response.setClientName("Игорь");
        response.setEvents(List.of());
        when(client.getClientSchedule(anyLong(), org.mockito.ArgumentMatchers.eq("Игорь"), org.mockito.ArgumentMatchers.any(), org.mockito.ArgumentMatchers.any()))
                .thenReturn(response);

        SendMessage select = singleSend(dispatch(text(COMMAND)));
        EditMessageText cal1 = singleEdit(dispatch(callback(buttonByText(select.getReplyMarkup(), "Игорь"))));
        LocalDate first = LocalDate.now().plusDays(3);
        EditMessageText cal2 = singleEdit(dispatch(callback(dataForValue(cal1.getReplyMarkup(), first.toString()))));
        EditMessageText result = singleEdit(dispatch(callback(dataForValue(cal2.getReplyMarkup(), first.toString()))));
        assertEquals("Игорь\n\n 📅 Встречи не запланированы", result.getText());
    }

    private String dataForValue(ReplyKeyboard markup, String value) {
        return flatButtons(markup).stream()
                .filter(b -> value.equals(extractCallback(b).getValue()))
                .map(InlineKeyboardButton::getCallbackData)
                .findFirst()
                .orElseThrow(() -> new AssertionError("Кнопка со значением " + value + " не найдена"));
    }
}
