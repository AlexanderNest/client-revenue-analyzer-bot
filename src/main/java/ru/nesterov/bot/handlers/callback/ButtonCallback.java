package ru.nesterov.bot.handlers.callback;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ButtonCallback {
    private String command;
    private String value;
    private String sessionId;
}
