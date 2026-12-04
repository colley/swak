package com.swak.test.common.util;

import com.swak.common.util.Base64Util;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link Base64Util} 的三组重载（String / byte[] / 带 urlSafe）互相委托，
 * 空值与空白一律返回 null，编码参数缺省时回落 UTF-8。
 */
@DisplayName("Base64Util 编解码")
class Base64UtilTest {

    private static final byte[] PLUS_SLASH = new byte[]{(byte) 0xFB, (byte) 0xFF};

    @Test
    @DisplayName("String 入参：UTF-8 编码后做标准 Base64")
    void encodeString() {
        assertThat(Base64Util.encode2Str("hello")).isEqualTo("aGVsbG8=");
        assertThat(Base64Util.encode2Str("中文")).isEqualTo("5Lit5paH");
    }

    @Test
    @DisplayName("显式编码会改变原文的字节序列")
    void encodeStringWithCharset() {
        assertThat(Base64Util.encode2Str("中", "GBK")).isEqualTo("1tA=");
        assertThat(Base64Util.encode2Str("中")).isEqualTo("5Lit");

        assertThat(Base64Util.encode("中", "GBK"))
                .isEqualTo("1tA=".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("String 入参为空或空白时返回 null（原文没有意义，不做空串编码）")
    void encodeBlankString() {
        assertThat(Base64Util.encode2Str((String) null)).isNull();
        assertThat(Base64Util.encode2Str("")).isNull();
        assertThat(Base64Util.encode2Str("   ")).isNull();
        assertThat(Base64Util.encode((String) null)).isNull();
        assertThat(Base64Util.encode("", "GBK")).isNull();
    }

    @Test
    @DisplayName("byte[] 入参为 null 时返回 null，不做 NPE")
    void encodeNullBytes() {
        assertThat(Base64Util.encode((byte[]) null)).isNull();
        assertThat(Base64Util.encode((byte[]) null, true)).isNull();
        assertThat(Base64Util.encode2Str((byte[]) null)).isNull();
        assertThat(Base64Util.encode2Str((byte[]) null, "GBK", true)).isNull();
    }

    @Test
    @DisplayName("urlSafe 只换字母表：+ / 变成 - _")
    void urlSafeAlphabet() {
        assertThat(Base64Util.encode(PLUS_SLASH, false))
                .isEqualTo("+/8=".getBytes(StandardCharsets.US_ASCII));
        // url-safe 分支不补 '='，这是 commons-codec 的行为，也是 RFC 4648 §5 允许的无填充形式
        assertThat(Base64Util.encode(PLUS_SLASH, true))
                .isEqualTo("-_8".getBytes(StandardCharsets.US_ASCII));
    }

    @Test
    @DisplayName("编码结果不带 MIME 换行（曾经尾部会多出 \\r\\n）")
    void noTrailingLineBreak() {
        assertThat(Base64Util.encode2Str("hello")).doesNotContain("\r", "\n");
        assertThat(Base64Util.encode2Str("hello")).isEqualTo("aGVsbG8=");
        assertThat(Base64Util.encode2Str("hello", "UTF-8", true)).doesNotContain("\r", "\n");
    }

    @Test
    @DisplayName("encode4url / decode4url 成对使用，可还原中文")
    void urlSafeRoundTrip() {
        String encoded = Base64Util.encode4url("中文");

        assertThat(encoded).isEqualTo("5Lit5paH");
        assertThat(Base64Util.decode4url(encoded)).isEqualTo("中文");
    }

    @Test
    @DisplayName("String 解码：空白返回 null，正常还原原文")
    void decodeString() {
        assertThat(Base64Util.decode2Str("aGVsbG8=")).isEqualTo("hello");
        assertThat(Base64Util.decode2Str("5Lit5paH", "UTF-8")).isEqualTo("中文");
        assertThat(Base64Util.decode2Str("")).isNull();
        assertThat(Base64Util.decode2Str((String) null)).isNull();
        assertThat(Base64Util.decode((String) null)).isNull();
        assertThat(Base64Util.decode("", "GBK")).isNull();
    }

    @Test
    @DisplayName("byte[] 解码：null 入参返回 null")
    void decodeNullBytes() {
        assertThat(Base64Util.decode((byte[]) null)).isNull();
        assertThat(Base64Util.decode((byte[]) null, true)).isNull();
        assertThat(Base64Util.decode2Str((byte[]) null)).isNull();
        assertThat(Base64Util.decode2Str((byte[]) null, "GBK", true)).isNull();
    }

    @Test
    @DisplayName("byte[] 解码可指定编码，与原编码对称")
    void decodeBytes() {
        assertThat(Base64Util.decode2Str("1tA=".getBytes(StandardCharsets.US_ASCII), "GBK"))
                .isEqualTo("中");
        assertThat(Base64Util.decode("5Lit5paH".getBytes(StandardCharsets.US_ASCII)))
                .isEqualTo("中文".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("encode / decode 字节级往返无损")
    void byteRoundTrip() {
        byte[] data = "round-trip".getBytes(StandardCharsets.UTF_8);

        assertThat(Base64Util.decode(Base64Util.encode(data))).isEqualTo(data);
    }
}
