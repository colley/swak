package com.swak.test.common.convert;

import com.swak.common.convert.impl.NumberConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Calendar;
import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.atomic.LongAdder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link NumberConverter} 覆盖：各类入参（Number/Date/Calendar/TemporalAccessor/Enum/布尔/字符串）
 * 到各目标数字类型的转换、Number 兜底分支与不支持类型。
 */
@DisplayName("NumberConverter 数字转换")
class NumberConverterTest {

    @Test
    @DisplayName("null 返回默认值，默认目标类型是 Number")
    void nullReturnsDefault() {
        assertThat(new NumberConverter().convert(null, 9)).isEqualTo(9);
        assertThat(new NumberConverter(Integer.class).convert(null, null)).isNull();
    }

    @Test
    @DisplayName("字符串按目标类型转换")
    void stringToNumber() {
        assertThat(new NumberConverter(Byte.class).convert("12", null)).isEqualTo((byte) 12);
        assertThat(new NumberConverter(Short.class).convert("12", null)).isEqualTo((short) 12);
        assertThat(new NumberConverter(Integer.class).convert("12", null)).isEqualTo(12);
        assertThat(new NumberConverter(Long.class).convert("12", null)).isEqualTo(12L);
        assertThat(new NumberConverter(Float.class).convert("12.5", null)).isEqualTo(12.5f);
        assertThat(new NumberConverter(Double.class).convert("12.5", null)).isEqualTo(12.5d);
        assertThat((BigDecimal) new NumberConverter(BigDecimal.class).convert("12.50", null))
                .isEqualByComparingTo("12.50");
        assertThat(new NumberConverter(BigInteger.class).convert("12", null))
                .isEqualTo(BigInteger.valueOf(12));
    }

    @Test
    @DisplayName("原子类型与 Number 兜底分支")
    void atomicAndNumberFallback() {
        assertThat(((AtomicInteger) new NumberConverter(AtomicInteger.class).convert("7", null)).get())
                .isEqualTo(7);
        assertThat(((AtomicLong) new NumberConverter(AtomicLong.class).convert("7", null)).get())
                .isEqualTo(7L);

        // 目标为 Number：Number 原样返回，布尔转 1/0，字符串交给 NumberUtils 推断
        assertThat(new NumberConverter(Number.class).convert(5L, null)).isEqualTo(5L);
        assertThat(new NumberConverter(Number.class).convert(true, null)).isEqualTo(1);
        assertThat(new NumberConverter(Number.class).convert(false, null)).isEqualTo(0);
        assertThat(new NumberConverter(Number.class).convert("12.5", null)).isEqualTo(12.5f);
    }

    @Test
    @DisplayName("Date / Calendar / TemporalAccessor 按毫秒时间戳转换")
    void temporalToNumber() {
        long millis = 1710469230000L;
        Calendar calendar = Calendar.getInstance();
        calendar.setTimeInMillis(millis);
        LocalDateTime dateTime = LocalDateTime.ofInstant(new Date(millis).toInstant(), ZoneId.systemDefault());

        NumberConverter converter = new NumberConverter(Long.class);

        assertThat(converter.convert(new Date(millis), null)).isEqualTo(millis);
        assertThat(converter.convert(calendar, null)).isEqualTo(millis);
        assertThat(converter.convert(dateTime, null)).isEqualTo(millis);
    }

    @Test
    @DisplayName("枚举按 ordinal 转换")
    void enumToNumber() {
        assertThat(new NumberConverter(Integer.class).convert(java.time.DayOfWeek.FRIDAY, null))
                .isEqualTo(java.time.DayOfWeek.FRIDAY.ordinal());
    }

    @Test
    @DisplayName("非法字符串抛 NumberFormatException，空串同样失败")
    void invalidString() {
        assertThatThrownBy(() -> new NumberConverter(Integer.class).convert("abc", null))
                .isInstanceOf(NumberFormatException.class);
        assertThatThrownBy(() -> new NumberConverter(Integer.class).convert("", null))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    @DisplayName("不支持的目标类型抛 UnsupportedOperationException")
    void unsupportedTarget() {
        assertThatThrownBy(() -> new NumberConverter(LongAdder.class).convert("1", null))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Unsupport Number type");
    }

    @Test
    @DisplayName("构造：null 目标类型退化为 Number")
    void nullTargetType() {
        assertThat(new NumberConverter(null).convert(3, null)).isEqualTo(3);
    }

    @Test
    @DisplayName("convertToStr：null 返默认值，其余走 toString")
    void convertToStr() {
        NumberConverter converter = new NumberConverter(Integer.class);

        assertThat(converter.convertToStr(null, "def")).isEqualTo("def");
        assertThat(converter.convertToStr(12, null)).isEqualTo("12");
    }
}
