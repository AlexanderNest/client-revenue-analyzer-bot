package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import ru.nesterov.bot.dto.GetActiveClientResponse;
import ru.nesterov.bot.handlers.implementation.invocable.stateful.deleteClient.DeleteClientHandler;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DeleteClientRegressionTest extends StatefulRegressionBaseTest {
    private static final String COMMAND = "Удалить клиента";

    @Autowired
    private DeleteClientHandler handler;

    private void stubClients() {
        GetActiveClientResponse c = new GetActiveClientResponse();
        c.setName("Ольга");
        when(client.getActiveClients(anyLong())).thenReturn(List.of(c));
    }

    @Test
    void confirmDeletionCallsBackendOnceAndReturnsFinalMessage() {
        stubClients();
        SendMessage select = singleSend(dispatch(text(COMMAND)));
        assertChatAndText(select, "Выберите клиента для удаления:");

        SendMessage approve = singleSend(dispatch(callback(buttonByText(select.getReplyMarkup(), "Ольга"))));
        assertEquals("Подтвердите удаление", approve.getText());
        assertKeyboardRows(approve, "Да|Нет");
        verify(client, never()).deleteClient(anyLong(), org.mockito.ArgumentMatchers.anyString());

        List<PartialBotApiMethod<?>> finish = dispatch(callback(approveButton(approve.getReplyMarkup(), true)));
        assertChatAndText(singleSend(finish), "Пользователь Ольга успешно удален.");
        verify(client, times(1)).deleteClient(eq(userId), eq("Ольга"));
    }

    @Test
    void cancelDeletionEditsMessageAndNeverCallsDelete() {
        stubClients();
        SendMessage select = singleSend(dispatch(text(COMMAND)));
        SendMessage approve = singleSend(dispatch(callback(buttonByText(select.getReplyMarkup(), "Ольга"))));

        EditMessageText finish = singleEdit(dispatch(callback(approveButton(approve.getReplyMarkup(), false))));
        assertEquals("Пользователь не удален.", finish.getText());
        assertEquals(String.valueOf(chatId), String.valueOf(finish.getChatId()));
        verify(client, never()).deleteClient(anyLong(), org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void emptyClientListShowsMessageWithoutDeletion() {
        when(client.getActiveClients(anyLong())).thenReturn(List.of());
        assertChatAndText(singleSend(dispatch(text(COMMAND))), "Нет доступных клиентов");
        verify(client, never()).deleteClient(anyLong(), org.mockito.ArgumentMatchers.anyString());
    }
}
