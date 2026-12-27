package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.params.ParameterizedTest;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientRequest;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.updateClient.UpdateClientHandler;

import java.util.List;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

class UpdateClientRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Обновить клиента";

    @Autowired
    private UpdateClientHandler handler;

    private void stubClients() {
        GetActiveClientResponse c1 = new GetActiveClientResponse();
        c1.setId(1);
        c1.setName("Борис");
        c1.setAcquisitionSource("Telegram");
        GetActiveClientResponse c2 = new GetActiveClientResponse();
        c2.setId(2);
        c2.setName("Анна");
        when(client.getActiveClients(org.mockito.ArgumentMatchers.anyLong())).thenReturn(List.of(c1, c2));
    }

    @ParameterizedTest(name = "name={0}, price={1}, desc={2}, phone={3}, source={4}")
    @MethodSource("combinations")
    void allThirtyTwoCombinationsOfFieldUpdatesProduceExpectedRequest(boolean changeName,
                                                                      boolean changePrice,
                                                                      boolean changeDescription,
                                                                      boolean changePhone,
                                                                      boolean changeAcquisitionSource) {
        stubClients();
        UpdateClientResponse response = new UpdateClientResponse();
        response.setName("Итоговое имя");
        response.setPricePerHour(3000);
        response.setDescription("Итоговое описание");
        response.setPhone("0000");
        response.setAcquisitionSource(changeAcquisitionSource ? "По рекомендации" : "Telegram");
        when(client.updateClient(anyLong(), any())).thenReturn(response);

        // 1. Команда и выбор клиента
        SendMessage selectPrompt = singleSend(dispatch(text(COMMAND)));
        assertEquals("Выберите клиента для обновления данных:", selectPrompt.getText());
        assertKeyboardRows(selectPrompt, "Анна", "Борис"); // сортировка по алфавиту

        List<PartialBotApiMethod<?>> afterSelect = dispatch(callback(buttonByText(selectPrompt.getReplyMarkup(), "Борис")));
        assertPrompt(afterSelect, "Обновить имя клиента?");

        // 2. Имя
        List<PartialBotApiMethod<?>> afterName = applyApproveAndOptionalInput(afterSelect,
                changeName, "Новое имя", "Введите новое имя:", "Обновить стоимость за час клиента?");

        // 3. Стоимость
        List<PartialBotApiMethod<?>> afterPrice = applyApproveAndOptionalInput(afterName,
                changePrice, "2750", "Введите новую стоимость клиента за час: ", "Обновить описание клиента?");

        // 4. Описание
        List<PartialBotApiMethod<?>> afterDesc = applyApproveAndOptionalInput(afterPrice,
                changeDescription, "Новое описание", "Введите новое описание клиента: ", "Обновить номер телефона клиента?");

        // 5. Телефон
        List<PartialBotApiMethod<?>> afterPhone = applyApproveAndOptionalInput(afterDesc,
                changePhone, "79990001122", "Введите новый номер телефона: ", "Обновить источник?");
        verify(client, times(0)).updateClient(anyLong(), any());

        // 6. Источник
        ReplyKeyboard lastKeyboard = keyboardOf(afterPhone);
        List<PartialBotApiMethod<?>> finish;
        if (changeAcquisitionSource) {
            List<PartialBotApiMethod<?>> askSource = dispatch(callback(approveButton(lastKeyboard, true)));
            assertPrompt(askSource, "Введите новый источник: ");
            verify(client, times(0)).updateClient(anyLong(), any());
            finish = dispatch(text("По рекомендации"));
        } else {
            finish = dispatch(callback(approveButton(lastKeyboard, false)));
        }

        String expectedText = String.join(System.lineSeparator(),
                "Клиент успешно обновлен!",
                "Имя: Итоговое имя",
                "Стоимость за час: 3000",
                "Описание: Итоговое описание",
                "Номер телефона: 0000",
                "Источник: " + response.getAcquisitionSource());
        if (changeAcquisitionSource) {
            assertEquals(expectedText, singleSend(finish).getText());
        } else {
            assertInstanceOf(EditMessageText.class, finish.get(0));
            assertEquals(expectedText, ((EditMessageText) finish.get(0)).getText());
        }

        ArgumentCaptor<UpdateClientRequest> captor = ArgumentCaptor.forClass(UpdateClientRequest.class);
        verify(client, times(1)).updateClient(eq(chatId), captor.capture());
        UpdateClientRequest req = captor.getValue();
        assertEquals("Борис", req.getClientName());
        if (changeName) assertEquals("Новое имя", req.getNewName());
        if (changePrice) assertEquals(2750, req.getPricePerHour());
        else assertNull(req.getPricePerHour());
        if (changeDescription) assertEquals("Новое описание", req.getDescription());
        else assertNull(req.getDescription());
        if (changePhone) assertEquals("79990001122", req.getPhone());
        else assertNull(req.getPhone());
        if (changeAcquisitionSource) assertEquals("По рекомендации", req.getAcquisitionSource());
        else assertNull(req.getAcquisitionSource());

        if (!changeName) assertNull(req.getNewName());
    }

    private List<PartialBotApiMethod<?>> applyApproveAndOptionalInput(List<PartialBotApiMethod<?>> previous,
                                                                      boolean change,
                                                                      String input,
                                                                      String inputPrompt,
                                                                      String nextPrompt) {
        ReplyKeyboard keyboard = keyboardOf(previous);
        if (change) {
            List<PartialBotApiMethod<?>> askInput = dispatch(callback(approveButton(keyboard, true)));
            assertPrompt(askInput, inputPrompt);
            List<PartialBotApiMethod<?>> next = dispatch(text(input));
            assertPrompt(next, nextPrompt);
            return next;
        } else {
            List<PartialBotApiMethod<?>> next = dispatch(callback(approveButton(keyboard, false)));
            assertPrompt(next, nextPrompt);
            return next;
        }
    }

    private void assertPrompt(List<PartialBotApiMethod<?>> result, String expectedText) {
        if (result.get(0) instanceof SendMessage sm) {
            assertEquals(expectedText, sm.getText());
        } else {
            EditMessageText em = singleEdit(result);
            assertEquals(expectedText, em.getText());
        }
    }

    private ReplyKeyboard keyboardOf(List<PartialBotApiMethod<?>> result) {
        if (result.get(0) instanceof SendMessage sm) {
            return sm.getReplyMarkup();
        }
        return ((EditMessageText) result.get(0)).getReplyMarkup();
    }

    static Stream<Arguments> combinations() {
        return Stream.of(Boolean.FALSE, Boolean.TRUE).flatMap(a ->
                Stream.of(Boolean.FALSE, Boolean.TRUE).flatMap(b ->
                        Stream.of(Boolean.FALSE, Boolean.TRUE).flatMap(c ->
                                Stream.of(Boolean.FALSE, Boolean.TRUE).flatMap(d ->
                                        Stream.of(Boolean.FALSE, Boolean.TRUE).map(e ->
                                                Arguments.of(a, b, c, d, e))))));
    }

    @org.junit.jupiter.api.Test
    void invalidPriceStopsUpdateWithoutBackendCall() {
        stubClients();
        SendMessage select = singleSend(dispatch(text(COMMAND)));
        List<PartialBotApiMethod<?>> namePrompt = dispatch(callback(buttonByText(select.getReplyMarkup(), "Анна")));
        List<PartialBotApiMethod<?>> nameInput = applyApproveAndOptionalInput(namePrompt, false, null, null, "Обновить стоимость за час клиента?");
        List<PartialBotApiMethod<?>> askPrice = dispatch(callback(approveButton(keyboardOf(nameInput), true)));
        assertPrompt(askPrice, "Введите новую стоимость клиента за час: ");

        List<PartialBotApiMethod<?>> error = dispatch(text("abc"));
        assertEquals("Возникла ошибка. Обратитесь к разработчику", singleSend(error).getText());
        verify(client, times(0)).updateClient(anyLong(), any());
    }
}