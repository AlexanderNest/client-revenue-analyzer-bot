package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import ru.nesterov.bot.dto.CreateUserRequest;
import ru.nesterov.bot.dto.CreateUserResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.createUser.CreateUserHandler;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class CreateUserRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Зарегистрироваться в боте";

    @org.springframework.beans.factory.annotation.Autowired
    private CreateUserHandler handler;

    private void stubCreateUserResponse() {
        when(client.createUser(any())).thenAnswer(inv -> {
            CreateUserRequest req = inv.getArgument(0);
            return CreateUserResponse.builder()
                    .userIdentifier(req.getUserIdentifier())
                    .mainCalendarId(req.getMainCalendarId())
                    .cancelledCalendarId(req.getCancelledCalendarId())
                    .build();
        });
    }

    @Test
    void unregisteredUserIsRoutedToCreateUserAndRegistersWithoutCancelledCalendar() {
        when(client.getUserByUsername(any())).thenReturn(null);
        stubCreateUserResponse();

        assertInstanceOf(CreateUserHandler.class, handlerService.getHandler(text(COMMAND)));

        List<PartialBotApiMethod<?>> first = dispatch(text(COMMAND));
        assertEquals(2, first.size());
        assertEquals("Для начала работы необходимо зарегистрироваться. Следуйте инструкциям ниже.",
                ((SendMessage) first.get(0)).getText());
        assertEquals("Введите ID основного календаря:", ((SendMessage) first.get(1)).getText());

        SendMessage question = singleSend(dispatch(text("main-cal-1")));
        assertEquals("Вы хотите сохранять информацию об отмененных мероприятиях с использованием второго календаря?",
                question.getText());
        assertKeyboardRows(question, "Да|Нет");

        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(question.getReplyMarkup(), false)));
        String expected = String.join(System.lineSeparator(),
                "Вы успешно зарегистрированы! ",
                "ID пользователя: " + chatId,
                "ID основного календаря: main-cal-1",
                "ID календаря с отмененными мероприятиями: null");
        assertEquals(expected, singleSend(finish).getText());

        ArgumentCaptor<CreateUserRequest> captor = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(client).createUser(captor.capture());
        CreateUserRequest req = captor.getValue();
        assertEquals("main-cal-1", req.getMainCalendarId());
        assertNull(req.getCancelledCalendarId());
        assertEquals(String.valueOf(chatId), req.getUserIdentifier());
        assertEquals("telegram", req.getSource());
        assertEquals(false, req.isCancelledCalendarEnabled());
    }

    @Test
    void registersWithAdditionalCalendarWhenUserConfirms() {
        when(client.getUserByUsername(any())).thenReturn(null);
        stubCreateUserResponse();

        dispatch(text(COMMAND));
        SendMessage question = singleSend(dispatch(text("main-2")));

        SendMessage secondCalendarPrompt = singleSend(dispatch(callback(approveButton(question.getReplyMarkup(), true))));
        assertEquals("Введите ID календаря с отмененными мероприятиями:", secondCalendarPrompt.getText());

        List<PartialBotApiMethod<?>> finish = dispatch(text("cancel-cal-2"));
        String expected = String.join(System.lineSeparator(),
                "Вы успешно зарегистрированы! ",
                "ID пользователя: " + chatId,
                "ID основного календаря: main-2",
                "ID календаря с отмененными мероприятиями: cancel-cal-2");
        assertEquals(expected, singleSend(finish).getText());

        ArgumentCaptor<CreateUserRequest> captor = ArgumentCaptor.forClass(CreateUserRequest.class);
        verify(client).createUser(captor.capture());
        assertEquals("cancel-cal-2", captor.getValue().getCancelledCalendarId());
        assertEquals("telegram", captor.getValue().getSource());
        assertEquals(true, captor.getValue().isCancelledCalendarEnabled());
    }

    @Test
    void alreadyRegisteredUserGetsInformationalMessage() {
        // getUserByUsername возвращает non-null (пользователь уже существует)
        List<PartialBotApiMethod<?>> result = handler.handle(text(COMMAND));
        assertEquals("Вы уже зарегистрированы и можете пользоваться функциями бота", singleSend(result).getText());
        verify(client, never()).createUser(any());
    }
}
