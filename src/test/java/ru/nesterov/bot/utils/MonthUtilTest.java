package ru.nesterov.bot.utils;

import org.junit.jupiter.api.Test;

import java.util.Calendar;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MonthUtilTest {
    @Test
    void getCurrentMonthReturnsZeroBasedCalendarMonth() {
        assertEquals(Calendar.getInstance().get(Calendar.MONTH), MonthUtil.getCurrentMonth());
    }
}
