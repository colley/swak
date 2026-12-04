package com.swak.test.common.util.date;

import com.swak.common.util.date.TemporalAccessorUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.Month;
import java.time.MonthDay;
import java.time.OffsetDateTime;
import java.time.OffsetTime;
import java.time.Year;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.chrono.IsoEra;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoField;
import java.time.temporal.UnsupportedTemporalTypeException;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link TemporalAccessorUtil} 覆盖：字段取值兜底、格式化（含 LocalDate/LocalTime/Instant 的
 * 类型不匹配重试）、解析、时间戳换算与区间判断。
 */
@DisplayName("TemporalAccessorUtil 时间访问器")
class TemporalAccessorUtilTest {

    private static final LocalDateTime DATE_TIME = LocalDateTime.of(2024, 3, 15, 10, 20, 30);
    private static final String PATTERN = "yyyy-MM-dd HH:mm:ss";

    @Test
    @DisplayName("get：支持的字段取值，不支持的字段返回字段最小值")
    void get() {
        assertThat(TemporalAccessorUtil.get(DATE_TIME, ChronoField.YEAR)).isEqualTo(2024);
        assertThat(TemporalAccessorUtil.get(Year.of(2024), ChronoField.MONTH_OF_YEAR))
                .isEqualTo((int) ChronoField.MONTH_OF_YEAR.range().getMinimum());
    }

    @Test
    @DisplayName("format(null) 返回 null，formatter 为 null 时用 ISO_LOCAL_DATE_TIME")
    void formatNullSafe() {
        assertThat(TemporalAccessorUtil.format(null, PATTERN)).isNull();
        assertThat(TemporalAccessorUtil.format((java.time.temporal.TemporalAccessor) null,
                DateTimeFormatter.ISO_DATE)).isNull();
        assertThat(TemporalAccessorUtil.format(DATE_TIME, (DateTimeFormatter) null))
                .isEqualTo("2024-03-15T10:20:30");
    }

    @Test
    @DisplayName("Month / DayOfWeek / Era / MonthDay 直接 toString，不走格式化")
    void formatEnumLikeTypes() {
        assertThat(TemporalAccessorUtil.format(Month.JANUARY, PATTERN)).isEqualTo("JANUARY");
        assertThat(TemporalAccessorUtil.format(DayOfWeek.MONDAY, PATTERN)).isEqualTo("MONDAY");
        assertThat(TemporalAccessorUtil.format(IsoEra.CE, PATTERN)).isEqualTo("CE");
        assertThat(TemporalAccessorUtil.format(MonthDay.of(3, 15), PATTERN)).isEqualTo("--03-15");
    }

    @Test
    @DisplayName("LocalDate 用日期时间格式：补 00:00:00 重试")
    void formatLocalDateWithTimePattern() {
        assertThat(TemporalAccessorUtil.format(LocalDate.of(2024, 3, 15), PATTERN))
                .isEqualTo("2024-03-15 00:00:00");
    }

    @Test
    @DisplayName("LocalTime 用日期时间格式：补当天日期重试")
    void formatLocalTimeWithDatePattern() {
        String result = TemporalAccessorUtil.format(LocalTime.of(10, 20, 30), PATTERN);

        assertThat(result).startsWith(LocalDate.now().toString()).endsWith("10:20:30");
    }

    @Test
    @DisplayName("Instant 格式化：按系统时区换算后再格式化")
    void formatInstant() {
        Instant instant = Instant.parse("2024-03-15T02:20:30Z");
        String expected = LocalDateTime.ofInstant(instant, ZoneId.systemDefault())
                .format(DateTimeFormatter.ofPattern(PATTERN));

        assertThat(TemporalAccessorUtil.format(instant, PATTERN)).isEqualTo(expected);
    }

    @Test
    @DisplayName("既不是 LocalDate/LocalTime/Instant 又不支持该字段时原样抛出")
    void formatRethrow() {
        assertThatThrownBy(() -> TemporalAccessorUtil.format(Year.of(2024), "HH:mm:ss"))
                .isInstanceOf(UnsupportedTemporalTypeException.class);
    }

    @Test
    @DisplayName("parse：两种重载都能解析出 Date，空串返回 null")
    void parse() {
        Date byPattern = TemporalAccessorUtil.parse("2024-03-15 10:20:30", PATTERN);
        Date byFormatter = TemporalAccessorUtil.parse("2024-03-15", DateTimeFormatter.ISO_LOCAL_DATE);

        assertThat(byPattern).isEqualTo(Date.from(DATE_TIME.atZone(ZoneId.systemDefault()).toInstant()));
        assertThat(byFormatter)
                .isEqualTo(Date.from(LocalDate.of(2024, 3, 15).atStartOfDay(ZoneId.systemDefault()).toInstant()));
        assertThat(TemporalAccessorUtil.parse("", PATTERN)).isNull();
        assertThat(TemporalAccessorUtil.parse(null, PATTERN)).isNull();
    }

    @Test
    @DisplayName("toEpochMilli：Month/DayOfWeek/Era 取枚举值，其余转时间戳")
    void toEpochMilli() {
        assertThat(TemporalAccessorUtil.toEpochMilli(Month.MARCH)).isEqualTo(3);
        assertThat(TemporalAccessorUtil.toEpochMilli(DayOfWeek.FRIDAY)).isEqualTo(5);
        assertThat(TemporalAccessorUtil.toEpochMilli(IsoEra.CE)).isEqualTo(1);
        assertThat(TemporalAccessorUtil.toEpochMilli(DATE_TIME))
                .isEqualTo(DATE_TIME.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli());
    }

    @Test
    @DisplayName("toInstant：各类时间对象都能换算，null 返回 null")
    void toInstant() {
        Instant instant = Instant.parse("2024-03-15T02:20:30Z");

        assertThat(TemporalAccessorUtil.toInstant(null)).isNull();
        assertThat(TemporalAccessorUtil.toInstant(instant)).isEqualTo(instant);
        assertThat(TemporalAccessorUtil.toInstant(DATE_TIME))
                .isEqualTo(DATE_TIME.atZone(ZoneId.systemDefault()).toInstant());
        assertThat(TemporalAccessorUtil.toInstant(ZonedDateTime.of(DATE_TIME, ZoneId.of("UTC"))))
                .isEqualTo(DATE_TIME.toInstant(ZoneOffset.UTC));
        assertThat(TemporalAccessorUtil.toInstant(OffsetDateTime.of(DATE_TIME, ZoneOffset.UTC)))
                .isEqualTo(DATE_TIME.toInstant(ZoneOffset.UTC));
        assertThat(TemporalAccessorUtil.toInstant(LocalDate.of(2024, 3, 15)))
                .isEqualTo(LocalDate.of(2024, 3, 15).atStartOfDay(ZoneId.systemDefault()).toInstant());
        assertThat(TemporalAccessorUtil.toInstant(LocalTime.of(10, 20, 30)))
                .isEqualTo(LocalTime.of(10, 20, 30).atDate(LocalDate.now())
                        .atZone(ZoneId.systemDefault()).toInstant());
        assertThat(TemporalAccessorUtil.toInstant(OffsetTime.of(LocalTime.of(10, 20, 30), ZoneOffset.UTC)))
                .isEqualTo(OffsetTime.of(LocalTime.of(10, 20, 30), ZoneOffset.UTC)
                        .atDate(LocalDate.now()).toInstant());
    }

    @Test
    @DisplayName("isIn：区间内为 true，默认含两端")
    void isInRange() {
        LocalDateTime begin = LocalDateTime.of(2024, 3, 1, 0, 0, 0);
        LocalDateTime end = LocalDateTime.of(2024, 3, 31, 23, 59, 59);

        assertThat(TemporalAccessorUtil.isIn(DATE_TIME, begin, end)).isTrue();
        assertThat(TemporalAccessorUtil.isIn(begin, begin, end)).isTrue();
        assertThat(TemporalAccessorUtil.isIn(end, begin, end)).isTrue();
        assertThat(TemporalAccessorUtil.isIn(begin.minusDays(1), begin, end)).isFalse();
        assertThat(TemporalAccessorUtil.isIn(end.plusDays(1), begin, end)).isFalse();
    }

    @Test
    @DisplayName("isIn：includeBegin/includeEnd 为 false 时端点不算在内")
    void isInExclusive() {
        LocalDateTime begin = LocalDateTime.of(2024, 3, 1, 0, 0, 0);
        LocalDateTime end = LocalDateTime.of(2024, 3, 31, 23, 59, 59);

        assertThat(TemporalAccessorUtil.isIn(begin, begin, end, false, true)).isFalse();
        assertThat(TemporalAccessorUtil.isIn(end, begin, end, true, false)).isFalse();
        assertThat(TemporalAccessorUtil.isIn(DATE_TIME, begin, end, false, false)).isTrue();
    }

    @Test
    @DisplayName("isIn：起点终点颠倒也能正确判断")
    void isInReversed() {
        LocalDateTime begin = LocalDateTime.of(2024, 3, 31, 0, 0, 0);
        LocalDateTime end = LocalDateTime.of(2024, 3, 1, 0, 0, 0);

        assertThat(TemporalAccessorUtil.isIn(DATE_TIME, begin, end)).isTrue();
    }

    @Test
    @DisplayName("isIn：任一参数为 null 抛 IllegalArgumentException")
    void isInNullArgs() {
        LocalDate date = LocalDate.of(2024, 3, 15);

        assertThatThrownBy(() -> TemporalAccessorUtil.isIn(null, date, date))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("参数不可为null");
        assertThatThrownBy(() -> TemporalAccessorUtil.isIn(date, null, date))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> TemporalAccessorUtil.isIn(date, date, null))
                .isInstanceOf(IllegalArgumentException.class);
    }
}
