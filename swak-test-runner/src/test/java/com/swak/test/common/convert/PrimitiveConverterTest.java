package com.swak.test.common.convert;

import com.swak.common.convert.impl.PrimitiveConverter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link PrimitiveConverter} 覆盖：构造校验、八种基本类型的转换（带默认值兜底）、
 * 不支持的原始类型（void）抛 UnsupportedOperationException。
 */
@DisplayName("PrimitiveConverter 基本类型转换")
class PrimitiveConverterTest {

    @Test
    @DisplayName("构造：null 抛 NPE，非原始类型抛 IllegalArgumentException")
    void constructor() {
        assertThatThrownBy(() -> new PrimitiveConverter(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("not allow null");

        assertThatThrownBy(() -> new PrimitiveConverter(String.class))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("is not a primitive class");
    }

    @Test
    @DisplayName("八种基本类型按目标类型转换")
    void convertPrimitives() {
        assertThat(new PrimitiveConverter(byte.class).convert("12", null)).isEqualTo((byte) 12);
        assertThat(new PrimitiveConverter(short.class).convert("12", null)).isEqualTo((short) 12);
        assertThat(new PrimitiveConverter(int.class).convert("12", null)).isEqualTo(12);
        assertThat(new PrimitiveConverter(long.class).convert("12", null)).isEqualTo(12L);
        assertThat(new PrimitiveConverter(float.class).convert("12.5", null)).isEqualTo(12.5f);
        assertThat(new PrimitiveConverter(double.class).convert("12.5", null)).isEqualTo(12.5d);
        assertThat(new PrimitiveConverter(char.class).convert("a", null)).isEqualTo('a');
        assertThat(new PrimitiveConverter(boolean.class).convert("true", null)).isEqualTo(true);
    }

    @Test
    @DisplayName("输入 null 时返回 defaultValue")
    void convertNull() {
        assertThat(new PrimitiveConverter(int.class).convert(null, 99)).isEqualTo(99);
        assertThat(new PrimitiveConverter(boolean.class).convert(null, false)).isEqualTo(false);
    }

    @Test
    @DisplayName("非数字字符串抛 NumberFormatException")
    void convertInvalidNumber() {
        assertThatThrownBy(() -> new PrimitiveConverter(int.class).convert("abc", null))
                .isInstanceOf(NumberFormatException.class);
    }

    @Test
    @DisplayName("void 是原始类型但不受支持，转换时抛 UnsupportedOperationException")
    void convertUnsupported() {
        assertThatThrownBy(() -> new PrimitiveConverter(void.class).convert("1", null))
                .isInstanceOf(UnsupportedOperationException.class)
                .hasMessageContaining("Unsupported target type");
    }

    @Test
    @DisplayName("getTargetType 返回构造时传入的原始类型")
    void targetType() {
        assertThat(new PrimitiveConverter(int.class).getTargetType()).isEqualTo(int.class);
        assertThat(new PrimitiveConverter(void.class).getTargetType()).isEqualTo(void.class);
    }

    @Test
    @DisplayName("convertToStr：null 返默认值，其余走 toString")
    void convertToStr() {
        PrimitiveConverter converter = new PrimitiveConverter(int.class);

        assertThat(converter.convertToStr(null, "def")).isEqualTo("def");
        assertThat(converter.convertToStr(12, null)).isEqualTo("12");
    }
}
