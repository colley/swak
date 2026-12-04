package com.swak.test.common.convert;

import com.swak.common.convert.impl.CalendarConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link CalendarConverter} 覆盖：Calendar 原样返回、Number/Date 按毫秒转、字符串按格式解析、
 * 反向格式化为字符串。
 */
@DisplayName("CalendarConverter 日历转换")
class CalendarConverterTest {

    private final CalendarConverter converter = new CalendarConverter();

    private static Calendar calendarOf(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(Date.from(LocalDateTime.of(year, month, day, 10, 20, 30)
                .atZone(ZoneId.systemDefault()).toInstant()));
        return calendar;
    }

    @Test
    @DisplayName("null 返回默认值")
    void nullReturnsDefault() {
        Calendar defaultValue = calendarOf(2024, 3, 15);

        assertThat(converter.convert(null, defaultValue)).isSameAs(defaultValue);
        assertThat(converter.convert(null, null)).isNull();
    }

    @Test
    @DisplayName("Calendar 直接原样返回")
    void calendarPassthrough() {
        Calendar source = calendarOf(2024, 3, 15);

        assertThat(converter.convert(source, null)).isSameAs(source);
    }

    @Test
    @DisplayName("Number 按毫秒时间戳转 Calendar")
    void numberToCalendar() {
        Calendar result = converter.convert(1710469230000L, null);

        assertThat(result.getTimeInMillis()).isEqualTo(1710469230000L);
    }

    @Test
    @DisplayName("Date 按时间转 Calendar")
    void dateToCalendar() {
        Date date = new Date(1710469230000L);

        assertThat(converter.convert(date, null).getTime()).isEqualTo(date);
    }

    @Test
    @DisplayName("字符串按 dataFormats[0] 解析")
    void stringToCalendar() {
        Calendar result = converter.convert("2024-03-15", null, "yyyy-MM-dd");

        assertThat(result.get(Calendar.YEAR)).isEqualTo(2024);
        assertThat(result.get(Calendar.MONTH)).isEqualTo(Calendar.MARCH);
        assertThat(result.get(Calendar.DAY_OF_MONTH)).isEqualTo(15);
    }

    @Test
    @DisplayName("字符串无法解析且未注册全局格式时返回 null，不抛异常")
    void stringWithoutFormat() {
        assertThat(converter.convert("2024-03-15", null)).isNull();
    }

    @Test
    @DisplayName("convertToStr：null 返默认值，指定格式时按格式输出")
    void convertToStr() {
        Calendar calendar = calendarOf(2024, 3, 15);

        assertThat(converter.convertToStr(null, "def")).isEqualTo("def");
        assertThat(converter.convertToStr(calendar, null, "yyyy-MM-dd")).isEqualTo("2024-03-15");
        assertThat(converter.convertToStr(calendar, null, "yyyy/MM/dd")).isEqualTo("2024/03/15");
    }
}
