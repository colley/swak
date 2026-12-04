package com.swak.test.common.util;

import com.swak.common.util.DatePattern;
import com.swak.common.util.DateTimeUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DateTimeUtils} 覆盖：字符串/Date/Calendar/Timestamp 互转、常用格式快捷方法、当天最后一秒与清零。
 * <p>断言一律基于系统默认时区构造，避免依赖具体时区。</p>
 */
@DisplayName("DateTimeUtils 日期时间转换")
class DateTimeUtilsTest {

    private static final String DATE_TIME = "2024-03-15 10:20:30";

    private static Date dateOf(int year, int month, int day, int hour, int minute, int second) {
        return Date.from(LocalDateTime.of(year, month, day, hour, minute, second)
                .atZone(ZoneId.systemDefault()).toInstant());
    }

    @Test
    @DisplayName("string2Date(str, pattern)：按指定模式解析")
    void string2DateWithPattern() {
        Date date = DateTimeUtils.string2Date("2024/03/15", "yyyy/MM/dd");

        assertThat(date).isEqualTo(dateOf(2024, 3, 15, 0, 0, 0));
    }

    @Test
    @DisplayName("string2Date：空串、格式不符、null 都返回 null")
    void string2DateFallback() {
        assertThat(DateTimeUtils.string2Date("", DatePattern.NORM_DATE_PATTERN)).isNull();
        assertThat(DateTimeUtils.string2Date(null, DatePattern.NORM_DATE_PATTERN)).isNull();
        assertThat(DateTimeUtils.string2Date("not-a-date", DatePattern.NORM_DATE_PATTERN)).isNull();
    }

    @Test
    @DisplayName("string2Date(str)：含冒号按日期时间解析，否则按日期解析")
    void string2DateAutoPattern() {
        assertThat(DateTimeUtils.string2Date(DATE_TIME)).isEqualTo(dateOf(2024, 3, 15, 10, 20, 30));
        assertThat(DateTimeUtils.string2Date("2024-03-15")).isEqualTo(dateOf(2024, 3, 15, 0, 0, 0));
    }

    @Test
    @DisplayName("string2Date(str)：null 与空串返回 null，不再 NPE")
    void string2DateNullSafe() {
        assertThat(DateTimeUtils.string2Date(null)).isNull();
        assertThat(DateTimeUtils.string2Date("")).isNull();
    }

    @Test
    @DisplayName("string2Calendar 两个重载：解析成功返回 Calendar，失败返回 null")
    void string2Calendar() {
        Calendar calendar = DateTimeUtils.string2Calendar(DATE_TIME);
        Calendar custom = DateTimeUtils.string2Calendar("2024/03/15", "yyyy/MM/dd");

        assertThat(calendar.getTime()).isEqualTo(dateOf(2024, 3, 15, 10, 20, 30));
        assertThat(custom.getTime()).isEqualTo(dateOf(2024, 3, 15, 0, 0, 0));
        assertThat(DateTimeUtils.string2Calendar("bad")).isNull();
        assertThat(DateTimeUtils.string2Calendar("bad", "yyyy")).isNull();
    }

    @Test
    @DisplayName("string2Timestamp：解析成功返回 Timestamp，失败返回 null")
    void string2Timestamp() {
        Timestamp timestamp = DateTimeUtils.string2Timestamp(DATE_TIME, DatePattern.NORM_DATETIME_PATTERN);

        assertThat(timestamp).isEqualTo(Timestamp.from(dateOf(2024, 3, 15, 10, 20, 30).toInstant()));
        assertThat(DateTimeUtils.string2Timestamp("bad", DatePattern.NORM_DATETIME_PATTERN)).isNull();
    }

    @Test
    @DisplayName("calendar2String 两个重载")
    void calendar2String() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTime(dateOf(2024, 3, 15, 10, 20, 30));

        assertThat(DateTimeUtils.calendar2String(calendar)).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.calendar2String(calendar, DatePattern.YYYYMMDD_PATTERN))
                .isEqualTo("20240315");
    }

    @Test
    @DisplayName("date2String(Date, format)：format 为空时用默认日期时间格式，date 为 null 返回 null")
    void date2String() {
        Date date = dateOf(2024, 3, 15, 10, 20, 30);

        assertThat(DateTimeUtils.date2String(date, DatePattern.NORM_DATE_PATTERN)).isEqualTo("2024-03-15");
        assertThat(DateTimeUtils.date2String(date, null)).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.date2String(date, "")).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.date2String((Date) null, DatePattern.NORM_DATE_PATTERN)).isNull();
        assertThat(DateTimeUtils.date2String(date)).isEqualTo(DATE_TIME);
    }

    @Test
    @DisplayName("date2String(Timestamp, format)：format 为空用默认格式，null 返回 null")
    void timestamp2String() {
        Timestamp timestamp = Timestamp.from(dateOf(2024, 3, 15, 10, 20, 30).toInstant());

        assertThat(DateTimeUtils.date2String(timestamp, DatePattern.NORM_DATE_PATTERN)).isEqualTo("2024-03-15");
        assertThat(DateTimeUtils.date2String(timestamp, null)).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.date2String(timestamp)).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.date2String((Timestamp) null)).isNull();
        assertThat(DateTimeUtils.date2String((Timestamp) null, DatePattern.NORM_DATE_PATTERN)).isNull();
    }

    @Test
    @DisplayName("sysTimeStr / getShortDateStr 按系统时间出串")
    void sysTimeStr() {
        assertThat(DateTimeUtils.sysTimeStr(DatePattern.PURE_DATE_PATTERN)).hasSize(8).containsOnlyDigits();
        assertThat(DateTimeUtils.sysTimeStr()).hasSize(DATE_TIME.length());
        assertThat(DateTimeUtils.getShortDateStr()).hasSize(10).matches("\\d{4}-\\d{2}-\\d{2}");
    }

    @Test
    @DisplayName("YYYYMMDD2String / fullDate2String / formatShortDate")
    void quickFormats() {
        Date date = dateOf(2024, 3, 15, 10, 20, 30);

        assertThat(DateTimeUtils.YYYYMMDD2String(date)).isEqualTo("20240315");
        assertThat(DateTimeUtils.YYYYMMDD2String()).hasSize(8).containsOnlyDigits();
        assertThat(DateTimeUtils.fullDate2String(date)).isEqualTo(DATE_TIME);
        assertThat(DateTimeUtils.formatShortDate(date)).isEqualTo("2024-03-15");
    }

    @Test
    @DisplayName("getLastTimeDay 取当天 23:59:59")
    void lastTimeDay() {
        Date date = DateTimeUtils.getLastTimeDay(dateOf(2024, 3, 15, 1, 2, 3));

        assertThat(DateTimeUtils.date2String(date)).isEqualTo("2024-03-15 23:59:59");
    }

    @Test
    @DisplayName("weekOfYear 以「年 + 周」拼接返回，gap 平移周数")
    void weekOfYear() {
        Date date = dateOf(2024, 3, 15, 0, 0, 0);

        String current = String.valueOf(DateTimeUtils.weekOfYear(date, 0));
        String later = String.valueOf(DateTimeUtils.weekOfYear(date, 1));
        String earlier = String.valueOf(DateTimeUtils.weekOfYear(date, -5));

        assertThat(current).startsWith("2024");
        assertThat(later).startsWith("2024").isNotEqualTo(current);
        assertThat(earlier).startsWith("2024").isNotEqualTo(current);
    }

    @Test
    @DisplayName("getCurrentTime 返回当前时间戳")
    void currentTime() {
        long before = System.currentTimeMillis();
        Timestamp now = DateTimeUtils.getCurrentTime();

        assertThat(now.getTime()).isBetween(before, System.currentTimeMillis());
    }

    @Test
    @DisplayName("resetTime2Zero 把时分秒毫秒清零，null 原样返回")
    void resetTime2Zero() {
        Date zeroed = DateTimeUtils.resetTime2Zero(dateOf(2024, 3, 15, 23, 59, 59));

        assertThat(DateTimeUtils.date2String(zeroed)).isEqualTo("2024-03-15 00:00:00");
        assertThat(DateTimeUtils.resetTime2Zero(null)).isNull();
    }
}
