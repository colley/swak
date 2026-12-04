package com.swak.test.common.convert;

import com.swak.common.convert.impl.DateConverter;
import com.swak.common.util.DatePattern;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Timestamp;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link DateConverter} 覆盖：TemporalAccessor/Calendar/Number/Date/字符串五类入参、
 * 13/23/19 位字符串的自动识别、目标类型包装（sql Date/Time/Timestamp）与不支持类型。
 */
@DisplayName("DateConverter 日期转换")
class DateConverterTest {

    private static final long MILLIS = 1710469230000L;

    private final DateConverter converter = new DateConverter(Date.class);

    /** 非 Date 家族的目标类型：用于验证 unsupported 分支 */
    public static class CustomDate extends Date {
        private static final long serialVersionUID = 1L;
    }

    @Test
    @DisplayName("null 返回默认值")
    void nullReturnsDefault() {
        Date defaultValue = new Date(MILLIS);

        assertThat(converter.convert(null, defaultValue)).isSameAs(defaultValue);
        assertThat(converter.convert(null, null)).isNull();
    }

    @Test
    @DisplayName("TemporalAccessor 按系统时区转成 Date")
    void temporalAccessor() {
        LocalDateTime dateTime = LocalDateTime.of(2024, 3, 15, 10, 20, 30);

        assertThat(converter.convert(dateTime, null))
                .isEqualTo(Date.from(dateTime.atZone(ZoneId.systemDefault()).toInstant()));
        assertThat(converter.convert(LocalDate.of(2024, 3, 15), null))
                .isEqualTo(Date.from(LocalDate.of(2024, 3, 15)
                        .atStartOfDay(ZoneId.systemDefault()).toInstant()));
    }

    @Test
    @DisplayName("Calendar 与 Number 按毫秒转换")
    void calendarAndNumber() {
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(MILLIS);

        assertThat(converter.convert(calendar, null).getTime()).isEqualTo(MILLIS);
        assertThat(converter.convert(MILLIS, null).getTime()).isEqualTo(MILLIS);
    }

    @Test
    @DisplayName("Date 原样转换（目标类型是 java.util.Date）")
    void date() {
        Date source = new Date(MILLIS);

        assertThat(converter.convert(source, null)).isSameAs(source);
    }

    @Test
    @DisplayName("13 位纯数字字符串按时间戳解析")
    void stringAsMillis() {
        assertThat(converter.convert(String.valueOf(MILLIS), null).getTime()).isEqualTo(MILLIS);
    }

    @Test
    @DisplayName("19 位与 23 位字符串按内置日期时间格式解析")
    void stringWithBuiltinPatterns() {
        Date seconds = converter.convert("2024-03-15 10:20:30", null);
        Date millis = converter.convert("2024-03-15 10:20:30.123", null);

        assertThat(seconds).isEqualTo(converter.convert("2024-03-15 10:20:30", null));
        assertThat(seconds.getTime() % 1000).isZero();
        assertThat(millis.getTime() % 1000).isEqualTo(123);
    }

    @Test
    @DisplayName("无格式的纯日期字符串按内容自动识别")
    void stringDateOnly() {
        assertThat(converter.convert("2024-03-15", null))
                .isEqualTo(Date.from(LocalDate.of(2024, 3, 15).atStartOfDay(ZoneId.systemDefault()).toInstant()));
    }

    @Test
    @DisplayName("指定 dataFormats 时按该格式解析")
    void stringWithDataFormat() {
        Date date = converter.convert("2024/03/15", null, "yyyy/MM/dd");

        assertThat(converter.convertToStr(date, null, "yyyy-MM-dd")).isEqualTo("2024-03-15");
    }

    @Test
    @DisplayName("字符串无法解析时回退默认值")
    void unparsableString() {
        assertThat(converter.convert("not-a-date", null, DatePattern.NORM_DATETIME_PATTERN)).isNull();
        assertThat(converter.convert("", new Date(MILLIS)).getTime()).isEqualTo(MILLIS);
    }

    @Test
    @DisplayName("目标类型为 sql Date/Time/Timestamp 时包装成对应类型")
    void sqlTargetTypes() {
        assertThat(new DateConverter(java.sql.Date.class).convert(MILLIS, null))
                .isInstanceOf(java.sql.Date.class);
        assertThat(new DateConverter(java.sql.Time.class).convert(MILLIS, null))
                .isInstanceOf(java.sql.Time.class);
        assertThat(new DateConverter(Timestamp.class).convert(MILLIS, null))
                .isInstanceOf(Timestamp.class);
    }

    @Test
    @DisplayName("不支持的目标类型抛 UnsupportedOperationException")
    void unsupportedTargetType() {
        assertThatThrownBy(() -> new DateConverter(CustomDate.class).convert(MILLIS, null))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Unsupported target Date type");
    }

    @Test
    @DisplayName("convertToStr：null 返默认值，指定格式按格式输出")
    void convertToStr() {
        Date date = new Date(MILLIS);

        assertThat(converter.convertToStr(null, "def")).isEqualTo("def");
        assertThat(converter.convertToStr(date, null, DatePattern.NORM_DATE_PATTERN))
                .hasSize(10);
    }
}
