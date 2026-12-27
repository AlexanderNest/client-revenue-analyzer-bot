package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.http.HttpStatus;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.nesterov.bot.dto.CreateClientRequest;
import ru.nesterov.bot.dto.CreateClientResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createClient.CreateClientHandler;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateClientRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Добавить клиента";

    @org.springframework.beans.factory.annotation.Autowired
    private CreateClientHandler handler;

    private void stubSuccessResponse() {
        Date startDate = new Date(1704067200000L); // 01.01.2024 UTC
        CreateClientResponse response = CreateClientResponse.builder()
                .name("Маша")
                .pricePerHour(2500)
                .description("Математика")
                .phone("89991234567")
                .acquisitionSource("Telegram")
                .startDate(startDate)
                .active(true)
                .build();
        when(client.createClient(any(), any())).thenReturn(response);
    }

    @Test
    void fullScenarioWithIdGenerationTruePassesAllDataAndFormatsResponse() {
        stubSuccessResponse();

        assertChatAndText(singleSend(dispatch(text(COMMAND))), "Введите имя");
        verify(client, never()).createClient(any(), any());

        assertChatAndText(singleSend(dispatch(text("Маша"))), "Введите стоимость за час");
        assertChatAndText(singleSend(dispatch(text("2500"))), "Введите описание");
        assertChatAndText(singleSend(dispatch(text("Математика"))), "Введите номер телефона");
        assertChatAndText(singleSend(dispatch(text("89991234567"))), "Введите источник");

        List<PartialBotApiMethod<?>> question = dispatch(text("Telegram"));
        SendMessage questionMessage = singleSend(question);
        assertChatAndText(questionMessage, "Включить генерацию нового имени, если клиент с таким именем уже существует?");
        assertKeyboardRows(questionMessage, "Да|Нет");
        verify(client, never()).createClient(any(), any());

        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(questionMessage.getReplyMarkup(), true)));
        String date = new SimpleDateFormat("dd.MM.yyyy").format(new Date(1704067200000L));
        String expected = String.join(System.lineSeparator(),
                "Клиент успешно зарегистрирован!",
                "Имя: Маша",
                "Стоимость за час: 2500",
                "Описание: Математика",
                "Дата начала встреч: " + date,
                "Номер телефона: 89991234567",
                "Источник: Telegram");
        assertChatAndText(singleSend(finish), expected);

        ArgumentCaptor<CreateClientRequest> captor = ArgumentCaptor.forClass(CreateClientRequest.class);
        verify(client, times(1)).createClient(eq(String.valueOf(chatId)), captor.capture());
        CreateClientRequest sent = captor.getValue();
        assertEquals("Маша", sent.getName());
        assertEquals(2500, sent.getPricePerHour());
        assertEquals("Математика", sent.getDescription());
        assertEquals("89991234567", sent.getPhone());
        assertEquals("Telegram", sent.getAcquisitionSource());
        assertEquals(Boolean.TRUE, sent.getIdGenerationNeeded());
    }

    @Test
    void scenarioWithIdGenerationFalseCreatesClientOnce() {
        stubSuccessResponse();
        dispatch(text(COMMAND));
        dispatch(text("Маша"));
        dispatch(text("2500"));
        dispatch(text("Математика"));
        dispatch(text("89991234567"));
        SendMessage q = singleSend(dispatch(text("Telegram")));

        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(q.getReplyMarkup(), false)));
        assertEquals(true, ((SendMessage) finish.get(0)).getText().startsWith("Клиент успешно зарегистрирован!"));
        verify(client, times(1)).createClient(eq(String.valueOf(chatId)), any(CreateClientRequest.class));
    }

    @Test
    void conflictByNameReturnsBackendMessageAndCallsBackendOnce() {
        CreateClientResponse conflict = CreateClientResponse.builder()
                .responseCode(HttpStatus.CONFLICT.value())
                .errorMessage("Клиент с таким именем уже существует")
                .build();
        when(client.createClient(any(), any())).thenReturn(conflict);

        dispatch(text(COMMAND));
        dispatch(text("Маша"));
        dispatch(text("1000"));
        dispatch(text("desc"));
        dispatch(text("123"));
        SendMessage q = singleSend(dispatch(text("Telegram")));

        List<PartialBotApiMethod<?>> result = dispatch(callback(approveButton(q.getReplyMarkup(), true)));
        assertChatAndText(singleSend(result), "Клиент с таким именем уже существует");
        verify(client, times(1)).createClient(eq(String.valueOf(chatId)), any());
    }

    @Test
    void conflictByPhoneReturnsBackendMessage() {
        CreateClientResponse conflict = CreateClientResponse.builder()
                .responseCode(HttpStatus.CONFLICT.value())
                .errorMessage("Клиент с таким телефоном уже существует")
                .build();
        when(client.createClient(any(), any())).thenReturn(conflict);

        dispatch(text(COMMAND));
        dispatch(text("Маша"));
        dispatch(text("1000"));
        dispatch(text("desc"));
        dispatch(text("999"));
        SendMessage q = singleSend(dispatch(text("Telegram")));

        assertChatAndText(singleSend(dispatch(callback(approveButton(q.getReplyMarkup(), false)))), conflict.getErrorMessage());
    }

    @Test
    void invalidPriceReturnsErrorMessageAndDoesNotCreateClient() {
        dispatch(text(COMMAND));
        dispatch(text("Маша"));

        List<PartialBotApiMethod<?>> result = dispatch(text("не число"));
        assertChatAndText(singleSend(result), "Возникла ошибка. Обратитесь к разработчику");
        verify(client, never()).createClient(any(), any());

        // После ошибки пользователь может заново запустить команду
        assertChatAndText(singleSend(dispatch(text(COMMAND))), "Введите имя");
    }

    @Test
    void restartAfterFinishAndCancelMidScenarioWork() {
        stubSuccessResponse();
        dispatch(text(COMMAND));
        dispatch(text("Маша"));
        dispatch(text("1500"));
        dispatch(text("d"));
        dispatch(text("777"));
        SendMessage q = singleSend(dispatch(text("Telegram")));
        dispatch(callback(approveButton(q.getReplyMarkup(), true)));

        // Новый сценарий после завершения
        assertChatAndText(singleSend(dispatch(text(COMMAND))), "Введите имя");
        // /cancel сбрасывает сценарий
        assertChatAndText(singleSend(dispatch(text("/cancel"))), "Контекст сброшен");
        assertInstanceOf(CreateClientHandler.class, handlerService.getHandler(text(COMMAND)));
        verify(client, times(1)).createClient(any(), any());
    }

    @Test
    void sameChatUsesActiveHandlerAndTwoChatsAreIndependent() {
        long otherChat = nextChatId();
        dispatch(text(COMMAND));

        assertEquals(CreateClientHandler.class, handlerService.getHandler(text("Промежуточный ввод")).getClass());

        // Другой чат не перехватывается чужим сценарием
        dispatch(text(otherChat, userId, COMMAND));
        List<PartialBotApiMethod<?>> otherStep = dispatch(text(otherChat, userId, "Чужое имя"));
        assertEquals("Введите стоимость за час", singleSend(otherStep).getText());

        List<PartialBotApiMethod<?>> ourStep = dispatch(text("Наше имя"));
        assertChatAndText(singleSend(ourStep), "Введите стоимость за час");
    }
}
