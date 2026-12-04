package com.swak.test.common.enums;

import com.swak.common.enums.Married;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Married} 的取值、默认值与布尔互转回归。
 * <p>
 * 库里的字段可能为 null（历史数据），所以 {@code isTrue/isFalse/convert}
 * 都带「默认值」重载，null 时必须回落到默认值而不是抛 NPE。
 */
@DisplayName("Married 婚姻状态枚举")
class MarriedTest {

    @Test
    @DisplayName("取值：YES=1、NO=0")
    void values() {
        assertThat(Married.YES.getValue()).isEqualTo(1);
        assertThat(Married.NO.getValue()).isZero();
    }

    @Test
    @DisplayName("isTrue(Integer)：null 走默认值，其余按 1 判定")
    void isTrueInteger() {
        assertThat(Married.isTrue(Integer.valueOf(1))).isTrue();
        assertThat(Married.isTrue(Integer.valueOf(0))).isFalse();
        assertThat(Married.isTrue((Integer) null)).isFalse();
        assertThat(Married.isTrue(null, true)).isTrue();
        assertThat(Married.isTrue(Integer.valueOf(9), true)).isFalse();
    }

    @Test
    @DisplayName("isFalse(Integer)：null 走默认值，其余按 0 判定")
    void isFalseInteger() {
        assertThat(Married.isFalse(Integer.valueOf(0))).isTrue();
        assertThat(Married.isFalse(Integer.valueOf(1))).isFalse();
        assertThat(Married.isFalse((Integer) null)).isFalse();
        assertThat(Married.isFalse(null, true)).isTrue();
    }

    @Test
    @DisplayName("isTrue(Boolean)：null 为 false")
    void isTrueBoolean() {
        assertThat(Married.isTrue(Boolean.TRUE)).isTrue();
        assertThat(Married.isTrue(Boolean.FALSE)).isFalse();
        assertThat(Married.isTrue((Boolean) null)).isFalse();
    }

    @Test
    @DisplayName("convert：true→1、false→0、null→默认值")
    void convert() {
        assertThat(Married.convert(Boolean.TRUE)).isEqualTo(1);
        assertThat(Married.convert(Boolean.FALSE)).isZero();
        assertThat(Married.convert(null)).isEqualTo(Married.NO.getValue());
        assertThat(Married.convert(null, 1)).isEqualTo(1);
    }
}
