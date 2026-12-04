package com.swak.test.common.enums;

import com.swak.common.enums.BooleanEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BooleanEnum} 的取值与判定回归。
 * <p>
 * 这个枚举在库里存的是 {@code 1/0}，接口层传的是字符串，
 * 所以「整型判定」和「字符串判定」必须都认 {@code "1"}，且对 null 一律为 false。
 */
@DisplayName("BooleanEnum 布尔枚举")
class BooleanEnumTest {

    @Test
    @DisplayName("get / getString：YES 是 1，NO 是 0")
    void get() {
        assertThat(BooleanEnum.YES.get()).isEqualTo(1);
        assertThat(BooleanEnum.NO.get()).isZero();
        assertThat(BooleanEnum.YES.getString()).isEqualTo("1");
        assertThat(BooleanEnum.NO.getString()).isEqualTo("0");
    }

    @Test
    @DisplayName("静态 yes：整型与字符串都只认同 YES")
    void staticYes() {
        assertThat(BooleanEnum.yes(Integer.valueOf(1))).isTrue();
        assertThat(BooleanEnum.yes(Integer.valueOf(0))).isFalse();
        assertThat(BooleanEnum.yes((Integer) null)).isFalse();

        assertThat(BooleanEnum.yes("1")).isTrue();
        assertThat(BooleanEnum.yes("0")).isFalse();
        assertThat(BooleanEnum.yes((String) null)).isFalse();
    }

    @Test
    @DisplayName("实例 eq：按自身取值比较整型与字符串")
    void instanceEq() {
        assertThat(BooleanEnum.YES.eq(Integer.valueOf(1))).isTrue();
        assertThat(BooleanEnum.YES.eq(Integer.valueOf(0))).isFalse();
        assertThat(BooleanEnum.NO.eq(Integer.valueOf(0))).isTrue();
        assertThat(BooleanEnum.NO.eq((Integer) null)).isFalse();

        assertThat(BooleanEnum.YES.eq("1")).isTrue();
        assertThat(BooleanEnum.NO.eq("1")).isFalse();
        assertThat(BooleanEnum.NO.eq((String) null)).isFalse();
    }
}
