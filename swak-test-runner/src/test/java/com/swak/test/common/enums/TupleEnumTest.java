package com.swak.test.common.enums;

import com.swak.common.enums.TupleEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link TupleEnum} 是「是/否 + 元组基数」的公共编码表，
 * {@code yes(Integer)} 是它唯一的方法，注意 null 安全。
 */
@DisplayName("TupleEnum 编码")
class TupleEnumTest {

    @Test
    @DisplayName("编码从 0 开始连续递增，与常量顺序一致")
    void values() {
        assertThat(TupleEnum.values()).hasSize(17);

        assertThat(TupleEnum.NO.getValue()).isZero();
        assertThat(TupleEnum.YES.getValue()).isEqualTo(1);
        assertThat(TupleEnum.TUPLE16.getValue()).isEqualTo(16);

        for (TupleEnum item : TupleEnum.values()) {
            assertThat(item.getValue()).isEqualTo(item.ordinal());
        }
    }

    @Test
    @DisplayName("yes 只认 1，null 与其它值都是 false")
    void yes() {
        assertThat(TupleEnum.yes(1)).isTrue();
        assertThat(TupleEnum.yes(0)).isFalse();
        assertThat(TupleEnum.yes(2)).isFalse();
        assertThat(TupleEnum.yes(null)).isFalse();
    }

    @Test
    @DisplayName("valueOf 只按常量名查找，非法名抛 IllegalArgumentException")
    void valueOf() {
        assertThat(TupleEnum.valueOf("YES")).isSameAs(TupleEnum.YES);
        // 按编码查不到，只能按常量名
        assertThatThrownBy(() -> TupleEnum.valueOf("1"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("1");
    }
}
