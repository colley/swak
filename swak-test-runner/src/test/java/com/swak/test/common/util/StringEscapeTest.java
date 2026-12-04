package com.swak.test.common.util;

import com.swak.common.util.StringEscape;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link StringEscape} 覆盖：SQL/JS 字符串里需要转义的控制字符与引号、外层单引号包裹、非空判断。
 */
@DisplayName("StringEscape 字面量转义")
class StringEscapeTest {

    @Test
    @DisplayName("不含特殊字符时原样返回同一个引用")
    void noEscapeNeeded() {
        String plain = "plain-text_123";

        assertThat(StringEscape.escapeRawString(plain)).isSameAs(plain);
        assertThat(StringEscape.escapeRawString("")).isEmpty();
    }

    @Test
    @DisplayName("逐类特殊字符转义：NUL、换行、回车、^Z、双引号、单引号、反斜杠")
    void escapeSpecialChars() {
        assertThat(StringEscape.escapeRawString("\u0000")).isEqualTo("\\0");
        assertThat(StringEscape.escapeRawString("\n")).isEqualTo("\\n");
        assertThat(StringEscape.escapeRawString("\r")).isEqualTo("\\r");
        assertThat(StringEscape.escapeRawString("\u001a")).isEqualTo("\\Z");
        assertThat(StringEscape.escapeRawString("\"")).isEqualTo("\\\"");
        assertThat(StringEscape.escapeRawString("'")).isEqualTo("\\'");
        assertThat(StringEscape.escapeRawString("\\")).isEqualTo("\\\\");
    }

    @Test
    @DisplayName("混合内容只转义特殊字符，普通字符保留")
    void escapeMixed() {
        assertThat(StringEscape.escapeRawString("a'b\"c\nd\\e\tf"))
                .isEqualTo("a\\'b\\\"c\\nd\\\\e\tf");
    }

    @Test
    @DisplayName("escapeString 用单引号包裹")
    void escapeStringWraps() {
        assertThat(StringEscape.escapeString("abc")).isEqualTo("'abc'");
        assertThat(StringEscape.escapeString("a'b")).isEqualTo("'a\\'b'");
    }

    @Test
    @DisplayName("escapeString 对已带单引号的值先去壳再包裹，不会双重转义")
    void escapeStringUnwraps() {
        assertThat(StringEscape.escapeString("'abc'")).isEqualTo("'abc'");
        assertThat(StringEscape.escapeString("'a b'")).isEqualTo("'a b'");
    }

    @Test
    @DisplayName("checkValNotNull：字符串看是否空白，其他类型只看是否为 null")
    void checkValNotNull() {
        assertThat(StringEscape.checkValNotNull("x")).isTrue();
        assertThat(StringEscape.checkValNotNull("  ")).isFalse();
        assertThat(StringEscape.checkValNotNull("")).isFalse();
        assertThat(StringEscape.checkValNotNull(1)).isTrue();
        assertThat(StringEscape.checkValNotNull(null)).isFalse();
        assertThat(StringEscape.checkValNotNull(new Object())).isTrue();
    }
}
