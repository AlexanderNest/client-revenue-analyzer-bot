package ru.nesterov.bot.handlers;

import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Chat;
import org.telegram.telegrambots.meta.api.objects.Message;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.User;

import java.lang.reflect.Field;

public final class HandlerTestSupport {
    private HandlerTestSupport() {
    }

    public static void setField(Object target, String fieldName, Object value) {
        for (Class<?> c = target.getClass(); c != null; c = c.getSuperclass()) {
            try {
                Field field = c.getDeclaredField(fieldName);
                field.setAccessible(true);
                field.set(target, value);
                return;
            } catch (NoSuchFieldException ignored) {
            } catch (IllegalAccessException e) {
                throw new IllegalStateException(e);
            }
        }
        throw new IllegalArgumentException("Field not found: " + fieldName + " on " + target.getClass());
    }

    public static Update messageUpdate(long chatId, long userId, String text) {
        Chat chat = new Chat();
        chat.setId(chatId);
        User user = new User();
        user.setId(userId);
        Message message = new Message();
        message.setText(text);
        message.setChat(chat);
        message.setFrom(user);
        message.setMessageId(42);
        Update update = new Update();
        update.setMessage(message);
        return update;
    }

    public static Update callbackUpdate(long chatId, long userId, String data) {
        return callbackUpdate(chatId, userId, data, "ivan_petrov");
    }

    public static Update callbackUpdate(long chatId, long userId, String data, String username) {
        Chat chat = new Chat();
        chat.setId(chatId);
        User user = new User();
        user.setId(userId);
        user.setUserName(username);
        Message message = new Message();
        message.setChat(chat);
        message.setMessageId(42);
        CallbackQuery query = new CallbackQuery();
        query.setData(data);
        query.setMessage(message);
        query.setFrom(user);
        query.setId("callback-1");
        Update update = new Update();
        update.setCallbackQuery(query);
        return update;
    }
}
