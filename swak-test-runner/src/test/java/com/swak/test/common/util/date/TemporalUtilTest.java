package com.swak.test.common.util.date;

import com.swak.common.util.date.TemporalUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.DayOfWeek;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.time.temporal.TemporalAdjusters;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link TemporalUtil} 覆盖：时间差、TimeUnit ↔ ChronoUnit 双向映射、时间平移与按星期调整。
 */
@DisplayName("TemporalUtil 时间计算")
class TemporalUtilTest {

    private static final LocalDateTime BASE = LocalDateTime.of(2024, 3, 15, 10, 0, 0);

    @Test
    @DisplayName("between 返回 Duration 或按单位计数")
    void between() {
        LocalDateTime later = BASE.plusHours(2).plusMinutes(30);

        assertThat(TemporalUtil.between(BASE, later)).isEqualTo(Duration.ofMinutes(150));
        assertThat(TemporalUtil.between(BASE, later, ChronoUnit.HOURS)).isEqualTo(2);
        assertThat(TemporalUtil.between(BASE, later, ChronoUnit.MINUTES)).isEqualTo(150);
    }

    @Test
    @DisplayName("toChronoUnit：七个 TimeUnit 常量逐一映射，null 返回 null")
    void toChronoUnit() {
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.NANOSECONDS)).isEqualTo(ChronoUnit.NANOS);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.MICROSECONDS)).isEqualTo(ChronoUnit.MICROS);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.MILLISECONDS)).isEqualTo(ChronoUnit.MILLIS);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.SECONDS)).isEqualTo(ChronoUnit.SECONDS);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.MINUTES)).isEqualTo(ChronoUnit.MINUTES);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.HOURS)).isEqualTo(ChronoUnit.HOURS);
        assertThat(TemporalUtil.toChronoUnit(TimeUnit.DAYS)).isEqualTo(ChronoUnit.DAYS);
        assertThat(TemporalUtil.toChronoUnit(null)).isNull();
    }

    @Test
    @DisplayName("toTimeUnit：七个 ChronoUnit 常量逐一映射，null 返回 null")
    void toTimeUnit() {
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.NANOS)).isEqualTo(TimeUnit.NANOSECONDS);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.MICROS)).isEqualTo(TimeUnit.MICROSECONDS);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.MILLIS)).isEqualTo(TimeUnit.MILLISECONDS);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.SECONDS)).isEqualTo(TimeUnit.SECONDS);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.MINUTES)).isEqualTo(TimeUnit.MINUTES);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.HOURS)).isEqualTo(TimeUnit.HOURS);
        assertThat(TemporalUtil.toTimeUnit(ChronoUnit.DAYS)).isEqualTo(TimeUnit.DAYS);
        assertThat(TemporalUtil.toTimeUnit(null)).isNull();
    }

    @Test
    @DisplayName("toTimeUnit：WEEKS 等更大单位无法映射，抛 IllegalArgumentException")
    void toTimeUnitUnsupported() {
        assertThatThrownBy(() -> TemporalUtil.toTimeUnit(ChronoUnit.WEEKS))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("ChronoUnit cannot be converted to TimeUnit");
    }

    @Test
    @DisplayName("offset(Temporal, number, unit)：null 返回 null，否则按单位平移")
    void offsetByUnit() {
        assertThat(TemporalUtil.offset(BASE, 3, ChronoUnit.DAYS)).isEqualTo(BASE.plusDays(3));
        assertThat(TemporalUtil.offset(BASE, -1, ChronoUnit.MONTHS)).isEqualTo(BASE.minusMonths(1));
        assertThat(TemporalUtil.<LocalDateTime>offset(null, 1, ChronoUnit.DAYS)).isNull();
    }

    @Test
    @DisplayName("offset(Temporal, DayOfWeek, isPrevious)：取严格的上一个/下一个指定星期")
    void offsetByDayOfWeek() {
        LocalDate friday = LocalDate.of(2024, 3, 15);

        assertThat((LocalDate) TemporalUtil.offset(friday, DayOfWeek.MONDAY, true))
                .isEqualTo(friday.with(TemporalAdjusters.previous(DayOfWeek.MONDAY)));
        assertThat((LocalDate) TemporalUtil.offset(friday, DayOfWeek.MONDAY, false))
                .isEqualTo(LocalDate.of(2024, 3, 18));
    }
}
