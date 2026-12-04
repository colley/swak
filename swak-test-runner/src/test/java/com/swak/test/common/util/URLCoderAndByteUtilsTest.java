package com.swak.test.common.util;

import com.swak.common.util.ByteUtils;
import com.swak.common.util.URLCoder;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link URLCoder} 与 {@link ByteUtils} 的边界回归。
 * <p>
 * 这两个工具类的共同点是「出错不抛异常」：URL 编解码失败时原样返回，
 * 字节转换对 null 返回空值，调用方因此可以直接串联使用。
 */
@DisplayName("URLCoder 与 ByteUtils")
class URLCoderAndByteUtilsTest {

    @Test
    @DisplayName("URLCoder：中文按 UTF-8 编解码可往返")
    void urlCoderRoundTrip() {
        String encoded = URLCoder.encode("中文 abc");

        assertThat(encoded).isEqualTo("%E4%B8%AD%E6%96%87+abc");
        assertThat(URLCoder.decode(encoded)).isEqualTo("中文 abc");
        assertThat(URLCoder.encode("中文 abc", StandardCharsets.UTF_8)).isEqualTo(encoded);
        assertThat(URLCoder.decode(encoded, StandardCharsets.UTF_8)).isEqualTo("中文 abc");
    }

    @Test
    @DisplayName("URLCoder：空格与特殊字符按 URLCodec 规则处理")
    void urlCoderSpecialChars() {
        assertThat(URLCoder.encode("a+b&c=d")).isEqualTo("a%2Bb%26c%3Dd");
        assertThat(URLCoder.decode("a%2Bb%26c%3Dd")).isEqualTo("a+b&c=d");
    }

    @Test
    @DisplayName("URLCoder：非法百分号转义原样返回，不抛异常")
    void urlCoderInvalidEscape() {
        assertThat(URLCoder.decode("%zz")).isEqualTo("%zz");
        assertThat(URLCoder.decode("%zz", StandardCharsets.UTF_8)).isEqualTo("%zz");
    }

    @Test
    @DisplayName("URLCoder：null 输入返回 null")
    void urlCoderNull() {
        assertThat(URLCoder.encode(null)).isNull();
        assertThat(URLCoder.decode(null)).isNull();
        assertThat(URLCoder.encode(null, StandardCharsets.UTF_8)).isNull();
        assertThat(URLCoder.decode(null, StandardCharsets.UTF_8)).isNull();
    }

    @Test
    @DisplayName("ByteUtils：字符串/对象转字节，null 给空数组")
    void toBytes() {
        assertThat(ByteUtils.toBytes("中文")).isEqualTo("中文".getBytes(StandardCharsets.UTF_8));
        assertThat(ByteUtils.toBytes((String) null)).isEmpty();
        assertThat(ByteUtils.toBytes((Object) null)).isEmpty();
        assertThat(ByteUtils.toBytes((Object) 42)).isEqualTo("42".getBytes(StandardCharsets.UTF_8));
    }

    @Test
    @DisplayName("ByteUtils：字节转字符串，null 给空串")
    void bytesToString() {
        assertThat(ByteUtils.toString("中文".getBytes(StandardCharsets.UTF_8))).isEqualTo("中文");
        assertThat(ByteUtils.toString(null)).isEmpty();
        assertThat(ByteUtils.toString(ByteUtils.EMPTY)).isEmpty();
    }

    @Test
    @DisplayName("ByteUtils：isEmpty / isNotEmpty")
    void emptyCheck() {
        assertThat(ByteUtils.isEmpty(null)).isTrue();
        assertThat(ByteUtils.isEmpty(ByteUtils.EMPTY)).isTrue();
        assertThat(ByteUtils.isEmpty(new byte[]{0})).isFalse();
        assertThat(ByteUtils.isNotEmpty(new byte[]{0})).isTrue();
        assertThat(ByteUtils.isNotEmpty(null)).isFalse();
    }

    @Test
    @DisplayName("URLCoder：charset 为 null 时吞掉异常原样返回")
    void urlCoderNullCharset() {
        assertThat(URLCoder.encode("中文", null)).isEqualTo("中文");
        assertThat(URLCoder.decode("%E4%B8%AD", null)).isEqualTo("%E4%B8%AD");
    }

    @Test
    @DisplayName("URLCoder 可实例化")
    void urlCoderInstantiable() {
        assertThat(new URLCoder()).isNotNull();
    }
}
