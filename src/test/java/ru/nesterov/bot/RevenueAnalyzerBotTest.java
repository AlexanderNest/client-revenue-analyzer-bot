package ru.nesterov.bot;

import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.telegram.telegrambots.meta.api.methods.BotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendDocument;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.InputFile;
import org.telegram.telegrambots.meta.api.objects.Update;
import ru.nesterov.bot.config.BotProperties;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.handlers.abstractions.CommandHandler;
import ru.nesterov.bot.handlers.service.HandlersService;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class RevenueAnalyzerBotTest {
    private final HandlersService handlersService = mock(HandlersService.class);
    private final KeyboardUpdateService keyboardUpdateService = mock(KeyboardUpdateService.class);
    private final ChatSerialExecutor chatSerialExecutor = mock(ChatSerialExecutor.class);
    private final BotProperties properties = new BotProperties();

    RevenueAnalyzerBotTest() {
        properties.setApiToken("123456:TestToken");
        properties.setUsername("test_bot");
    }

    @Test
    void handleUpdateSendsHandlerMessagesEnrichedWithKeyboardAndSupportsDocuments() throws Exception {
        RevenueAnalyzerBot bot = spy(new RevenueAnalyzerBot(properties, handlersService, keyboardUpdateService, chatSerialExecutor));
        List<Object> executed = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        doAnswer(inv -> {
            executed.add(inv.getArgument(0));
            return null;
        }).when(bot).execute(any(BotApiMethod.class));
        doAnswer(inv -> {
            executed.add(inv.getArgument(0));
            return null;
        }).when(bot).execute(any(SendDocument.class));

        Update update = HandlerTestSupport.messageUpdate(77L, 10L, "cmd");
        CommandHandler handler = mock(CommandHandler.class);
        SendMessage mainMessage = new SendMessage("77", "Ответ");
        SendDocument document = new SendDocument("77", new InputFile(new ByteArrayInputStream("pdf".getBytes(StandardCharsets.UTF_8)), "report.pdf"));
        SendMessage keyboardMessage = new SendMessage("77", "Меню");

        when(handlersService.getHandler(update)).thenReturn(handler);
        when(handler.handle(update)).thenReturn(List.of(mainMessage, document));
        when(keyboardUpdateService.getUpdateKeyboard(update)).thenReturn(List.of(keyboardMessage));

        bot.handleUpdate(update);

        assertEquals(3, executed.size());
        assertTrue(executed.contains(mainMessage));
        assertTrue(executed.contains(keyboardMessage));
        assertTrue(executed.stream().anyMatch(o -> o instanceof SendDocument));
    }

    @Test
    void handleUpdateSendsExceptionMessageWhenHandlerFails() throws Exception {
        RevenueAnalyzerBot bot = spy(new RevenueAnalyzerBot(properties, handlersService, keyboardUpdateService, chatSerialExecutor));
        List<Object> executed = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        doAnswer(inv -> {
            executed.add(inv.getArgument(0));
            return null;
        }).when(bot).execute(any(BotApiMethod.class));

        Update update = HandlerTestSupport.messageUpdate(99L, 10L, "cmd");
        CommandHandler handler = mock(CommandHandler.class);
        when(handlersService.getHandler(update)).thenReturn(handler);
        when(handler.handle(update)).thenThrow(new IllegalStateException("Понятная ошибка"));

        bot.handleUpdate(update);

        assertEquals(1, executed.size());
        SendMessage sent = (SendMessage) executed.get(0);
        assertEquals("Понятная ошибка", sent.getText());
        assertEquals("99", sent.getChatId());
    }

    @Test
    void handleUpdateUsesFallbackTextWhenExceptionMessageIsNull() throws Exception {
        RevenueAnalyzerBot bot = spy(new RevenueAnalyzerBot(properties, handlersService, keyboardUpdateService, chatSerialExecutor));
        List<Object> executed = java.util.Collections.synchronizedList(new java.util.ArrayList<>());
        doAnswer(inv -> {
            executed.add(inv.getArgument(0));
            return null;
        }).when(bot).execute(any(BotApiMethod.class));

        Update update = HandlerTestSupport.messageUpdate(99L, 10L, "cmd");
        CommandHandler handler = mock(CommandHandler.class);
        when(handlersService.getHandler(update)).thenReturn(handler);
        when(handler.handle(update)).thenThrow(new IllegalStateException());

        bot.handleUpdate(update);

        assertEquals("Возникла ошибка. Обратитесь к разработчику", ((SendMessage) executed.get(0)).getText());
    }

    @Test
    void handleUpdateDoesNothingWhenNoHandlerFound() {
        RevenueAnalyzerBot bot = new RevenueAnalyzerBot(properties, handlersService, keyboardUpdateService, chatSerialExecutor);
        Update update = HandlerTestSupport.messageUpdate(1L, 1L, "unknown");
        when(handlersService.getHandler(update)).thenReturn(null);

        bot.handleUpdate(update);

        verify(keyboardUpdateService, never()).getUpdateKeyboard(any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void onUpdateReceivedDelegatesTaskToChatSerialExecutorAndGetBotUsernameMatchesProperties() {
        RevenueAnalyzerBot bot = new RevenueAnalyzerBot(properties, handlersService, keyboardUpdateService, chatSerialExecutor);
        Update update = HandlerTestSupport.messageUpdate(555L, 1L, "cmd");

        bot.onUpdateReceived(update);

        ArgumentCaptor<Runnable> captor = ArgumentCaptor.forClass(Runnable.class);
        verify(chatSerialExecutor).execute(eq(555L), captor.capture());
        assertEquals("test_bot", bot.getBotUsername());
    }
}
