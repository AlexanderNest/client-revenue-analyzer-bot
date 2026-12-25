package ru.nesterov.bot.handlers.service;

import org.springframework.stereotype.Service;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;
import ru.nesterov.bot.session.StatefulSession;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Единая точка управления активными stateful-сессиями.
 * На один chatId существует не более одной сессии; хранение только в памяти.
 */
@Service
public class StatefulSessionService {
    private final Map<Long, StatefulSession<?, ?>> sessionsByChat = new ConcurrentHashMap<>();

    public <STATE extends Enum<STATE>, MEMORY> StatefulSession<STATE, MEMORY> createSession(
            long chatId, StatefulCommandHandler<STATE, MEMORY> handler) {
        StatefulSession<STATE, MEMORY> session = new StatefulSession<>(
                generateSessionId(),
                chatId,
                handler,
                handler.getInitialState(),
                handler.createMemory()
        );
        // put атомарно заменяет предыдущую сессию чата: один чат — один активный сценарий
        sessionsByChat.put(chatId, session);
        return session;
    }

    public Optional<StatefulSession<?, ?>> getSession(long chatId) {
        return Optional.ofNullable(sessionsByChat.get(chatId));
    }

    public void removeSession(long chatId) {
        sessionsByChat.remove(chatId);
    }

    public void reset(long chatId) {
        removeSession(chatId);
    }

    public void clear() {
        sessionsByChat.clear();
    }

    public int activeSessionCount() {
        return sessionsByChat.size();
    }

    private String generateSessionId() {
        return UUID.randomUUID().toString().replace("-", "").substring(0, 8);
    }
}
