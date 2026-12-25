package ru.nesterov.bot.handlers.regression;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.ReplyKeyboard;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.dto.Role;
import ru.nesterov.bot.handlers.AllHandlersConfig;
import ru.nesterov.bot.handlers.RegisteredUserHandlerTest;
import ru.nesterov.bot.handlers.abstractions.CommandHandler;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.handlers.callback.ButtonCallback;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.when;

/**
 * Общая инфраструктура регрессионных тестов stateful-сценариев.
 * Сценарии прогоняются через маршрутизацию HandlersService, изолированы по chatId
 * и не обращаются к реальному Telegram или backend.
 */
@SpringBootTest(classes = AllHandlersConfig.class)
public abstract class StatefulRegressionBaseTest extends RegisteredUserHandlerTest {
    private static final AtomicLong CHAT_SEQUENCE = new AtomicLong(10_000_000L);

    @Autowired
    protected List<StatefulCommandHandler<?, ?>> statefulHandlers;

    protected long chatId;
    protected long userId;

    @BeforeEach
    void initChatAndDefaults() {
        chatId = nextChatId();
        userId = chatId + 5_000_000L;
        GetUserResponse user = GetUserResponse.builder()
                .userId(userId)
                .username(String.valueOf(userId))
                .mainCalendarId("mainCalendar")
                .isCancelledCalendarEnabled(true)
                .cancelledCalendarId("cancelCalendar")
                .role(Role.USER)
                .build();
        when(client.getUserByUsername(any())).thenReturn(user);
    }

    @AfterEach
    void cleanUpState() {
        for (StatefulCommandHandler<?, ?> handler : statefulHandlers) {
            handler.resetState(chatId);
        }
    }

    protected static long nextChatId() {
        return CHAT_SEQUENCE.incrementAndGet();
    }

    /** Маршрутизация + обработка, аналогично выбору и вызову обработчика в RevenueAnalyzerBot. */
    protected List<PartialBotApiMethod<?>> dispatch(Update update) {
        CommandHandler handler = handlerService.getHandler(update);
        assertNotNull(handler, "HandlersService не вернул обработчик");
        return handler.handle(update);
    }

    protected Update text(String text) {
        return text(chatId, userId, text);
    }

    protected Update text(long chat, long user, String text) {
        Chat chatObj = new Chat();
        chatObj.setId(chat);
        User userObj = new User();
        userObj.setId(user);

        Message message = new Message();
        message.setMessageId(100);
        message.setText(text);
        message.setChat(chatObj);
        message.setFrom(userObj);

        Update update = new Update();
        update.setUpdateId((int) (chat % Integer.MAX_VALUE));
        update.setMessage(message);
        return update;
    }

    protected Update callback(String callbackCommand, String value) {
        ButtonCallback cb = new ButtonCallback();
        cb.setCommand(callbackCommand);
        cb.setValue(value);
        return rawCallback(buttonCallbackService.getTelegramButtonCallbackString(cb));
    }

    protected Update callback(ButtonCallback callback) {
        return rawCallback(buttonCallbackService.getTelegramButtonCallbackString(callback));
    }

    protected Update callback(String callbackData) {
        return rawCallback(callbackData);
    }

    protected Update callback(InlineKeyboardButton button) {
        return rawCallback(button.getCallbackData());
    }

    protected Update rawCallback(String callbackData) {
        return rawCallback(chatId, userId, 100, callbackData);
    }

    protected Update rawCallback(long chat, long user, int messageId, String callbackData) {
        Chat chatObj = new Chat();
        chatObj.setId(chat);
        User userObj = new User();
        userObj.setId(user);

        Message message = new Message();
        message.setMessageId(messageId);
        message.setChat(chatObj);

        CallbackQuery callbackQuery = new CallbackQuery();
        callbackQuery.setId("cbq-" + System.nanoTime());
        callbackQuery.setFrom(userObj);
        callbackQuery.setMessage(message);
        callbackQuery.setData(callbackData);

        Update update = new Update();
        update.setCallbackQuery(callbackQuery);
        return update;
    }

    protected SendMessage singleSend(List<PartialBotApiMethod<?>> result) {
        List<SendMessage> messages = sendMessages(result);
        assertEquals(1, messages.size(), "Ожидалось ровно одно SendMessage, получено: " + result);
        return messages.get(0);
    }

    protected List<SendMessage> sendMessages(List<PartialBotApiMethod<?>> result) {
        return result.stream().filter(SendMessage.class::isInstance).map(SendMessage.class::cast).toList();
    }

    protected EditMessageText singleEdit(List<PartialBotApiMethod<?>> result) {
        List<EditMessageText> edits = editMessages(result);
        assertEquals(1, edits.size(), "Ожидалось ровно одно EditMessageText, получено: " + result);
        return edits.get(0);
    }

    protected List<EditMessageText> editMessages(List<PartialBotApiMethod<?>> result) {
        return result.stream().filter(EditMessageText.class::isInstance).map(EditMessageText.class::cast).toList();
    }

    protected SendDocument singleDocument(List<PartialBotApiMethod<?>> result) {
        List<SendDocument> docs = result.stream().filter(SendDocument.class::isInstance).map(SendDocument.class::cast).toList();
        assertEquals(1, docs.size(), "Ожидался ровно один SendDocument, получено: " + result);
        return docs.get(0);
    }

    protected void assertChatAndText(SendMessage message, String expectedText) {
        assertEquals(String.valueOf(chatId), message.getChatId());
        assertEquals(expectedText, message.getText());
    }

    protected void assertKeyboardRows(SendMessage message, String... expectedRows) {
        List<List<InlineKeyboardButton>> rows = rows(message.getReplyMarkup());
        List<String> actual = new ArrayList<>();
        for (List<InlineKeyboardButton> row : rows) {
            actual.add(String.join("|", row.stream().map(InlineKeyboardButton::getText).toList()));
        }
        assertEquals(List.of(expectedRows), actual);
    }

    protected List<List<InlineKeyboardButton>> rows(ReplyKeyboard markup) {
        assertInstanceOf(InlineKeyboardMarkup.class, markup);
        return ((InlineKeyboardMarkup) markup).getKeyboard();
    }

    protected List<InlineKeyboardButton> flatButtons(ReplyKeyboard markup) {
        return rows(markup).stream().flatMap(List::stream).toList();
    }

    /** Возвращает кнопку «Да» или «Нет» из inline-клавиатуры сообщения. */
    protected InlineKeyboardButton approveButton(ReplyKeyboard markup, boolean yes) {
        String label = yes ? "Да" : "Нет";
        return flatButtons(markup).stream()
                .filter(b -> label.equals(b.getText()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Не найдена кнопка " + label));
    }

    /** Находит inline-кнопку по видимому тексту (без учёта маркера текущего месяца). */
    protected InlineKeyboardButton buttonByText(ReplyKeyboard markup, String text) {
        return flatButtons(markup).stream()
                .filter(b -> b.getText().equals(text) || b.getText().endsWith(" " + text))
                .findFirst()
                .orElseThrow(() -> new AssertionError("Не найдена кнопка с текстом " + text));
    }

    protected ButtonCallback extractCallback(InlineKeyboardButton button) {
        String data = button.getCallbackData();
        if (!data.contains(":") && !data.startsWith("{")) {
            ButtonCallback ignore = new ButtonCallback();
            ignore.setValue(data);
            return ignore;
        }
        if (data.startsWith("{")) {
            try {
                return objectMapper.readValue(data, ButtonCallback.class);
            } catch (Exception e) {
                throw new AssertionError(e);
            }
        }
        return buttonCallbackService.buildButtonCallback(data);
    }
}
