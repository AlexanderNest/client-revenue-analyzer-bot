package ru.nesterov.bot.session;

import lombok.Getter;
import lombok.Setter;
import ru.nesterov.bot.handlers.abstractions.StatefulCommandHandler;

@Getter
public class StatefulSession<STATE, MEMORY> {
    private final String sessionId;
    private final long chatId;
    private final StatefulCommandHandler<?, ?> handler;
    private final MEMORY memory;
    @Setter
    private STATE currentState;

    public StatefulSession(String sessionId, long chatId,
                           StatefulCommandHandler<?, ?> handler,
                           STATE initialState, MEMORY memory) {
        this.sessionId = sessionId;
        this.chatId = chatId;
        this.handler = handler;
        this.currentState = initialState;
        this.memory = memory;
    }
}
