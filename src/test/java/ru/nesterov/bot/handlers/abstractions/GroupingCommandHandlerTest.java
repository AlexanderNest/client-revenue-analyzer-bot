package ru.nesterov.bot.handlers.abstractions;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.telegram.telegrambots.meta.api.methods.PartialBotApiMethod;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import ru.nesterov.bot.dto.GetUserResponse;
import ru.nesterov.bot.dto.Role;
import ru.nesterov.bot.handlers.HandlerTestSupport;
import ru.nesterov.bot.handlers.service.ButtonCallbackService;
import ru.nesterov.bot.integration.ClientRevenueAnalyzerIntegrationClient;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class GroupingCommandHandlerTest {
    private static final String GROUP_COMMAND = "Администрирование";

    private final ClientRevenueAnalyzerIntegrationClient client = mock(ClientRevenueAnalyzerIntegrationClient.class);
    private GroupingCommandHandler group;

    @BeforeEach
    void setUp() {
        group = new GroupingCommandHandler(List.of(child("Первая", 2), child("Вторая", 1))) {
            @Override
            public String getCommand() {
                return GROUP_COMMAND;
            }

            @Override
            protected List<Role> getApplicableRoles() {
                return List.of(Role.ADMIN);
            }
        };
        HandlerTestSupport.setField(group, "client", client);
        HandlerTestSupport.setField(group, "buttonCallbackService", new ButtonCallbackService(List.of()));
    }

    @Test
    void isDisplayedIsFalseWhenUserNotFoundInSystem() {
        when(client.getUserByUsername(any())).thenReturn(null);
        assertFalse(group.isDisplayed(HandlerTestSupport.messageUpdate(5L, 5L, GROUP_COMMAND)));
    }

    @Test
    void isDisplayedIsFalseWhenUserRoleNotApplicable() {
        GetUserResponse user = new GetUserResponse();
        user.setRole(Role.USER);
        when(client.getUserByUsername(any())).thenReturn(user);
        assertFalse(group.isDisplayed(HandlerTestSupport.messageUpdate(5L, 5L, GROUP_COMMAND)));
    }

    @Test
    void isDisplayedIsTrueWhenUserRoleApplicable() {
        GetUserResponse user = new GetUserResponse();
        user.setRole(Role.ADMIN);
        when(client.getUserByUsername(any())).thenReturn(user);
        assertTrue(group.isDisplayed(HandlerTestSupport.messageUpdate(5L, 5L, GROUP_COMMAND)));
    }

    @Test
    void isApplicableOnlyForExactGroupCommandText() {
        assertTrue(group.isApplicable(HandlerTestSupport.messageUpdate(5L, 5L, GROUP_COMMAND)));
        assertFalse(group.isApplicable(HandlerTestSupport.messageUpdate(5L, 5L, "Другая группа")));
        assertFalse(group.isApplicable(HandlerTestSupport.callbackUpdate(5L, 5L, "0:val")));
    }

    @Test
    void handleBuildsInlineKeyboardOfChildCommandsSortedByOrder() {
        SendMessage message = (SendMessage) group.handle(
                HandlerTestSupport.messageUpdate(5L, 5L, GROUP_COMMAND)).get(0);
        InlineKeyboardMarkup markup = (InlineKeyboardMarkup) message.getReplyMarkup();

        assertEquals("Вторая", markup.getKeyboard().get(0).get(0).getText());
        assertEquals(2, markup.getKeyboard().size());
    }

    private InvocableCommandHandler child(String command, int order) {
        return new InvocableCommandHandler() {
            @Override
            public String getCommand() {
                return command;
            }

            @Override
            public int getOrder() {
                return order;
            }

            @Override
            public List<PartialBotApiMethod<?>> handle(Update update) {
                return List.of();
            }
        };
    }
}
