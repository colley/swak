package com.swak.test.common.util;

import com.swak.common.util.DigestUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DigestUtils} 的摘要格式回归。
 * <p>
 * 重点是三个 {@code md5} 重载必须返回同一种表示（小写十六进制字符串），
 * 否则「按字符串算的摘要」和「按流算的摘要」永远对不上。
 */
@DisplayName("DigestUtils 摘要工具")
class DigestUtilsTest {

    private static final String HELLO_MD5 = "5d41402abc4b2a76b9719d911017c592";

    private static final String HELLO_SHA1 = "aaf4c61ddcc5e8a2dabede0f3b482cd9aea9434d";

    @Test
    @DisplayName("md5(String) 与 md5(byte[]) 结果一致且为标准小写十六进制")
    void md5StringAndBytes() {
        assertThat(DigestUtils.md5("hello")).isEqualTo(HELLO_MD5);
        assertThat(DigestUtils.md5("hello".getBytes(StandardCharsets.UTF_8))).isEqualTo(HELLO_MD5);
        assertThat(DigestUtils.md5("")).isEqualTo("d41d8cd98f00b204e9800998ecf8427e");
    }

    @Test
    @DisplayName("md5(InputStream) 与 md5(String) 返回同一种十六进制表示")
    void md5Stream() {
        InputStream in = new ByteArrayInputStream("hello".getBytes(StandardCharsets.UTF_8));

        assertThat(DigestUtils.md5(in)).isEqualTo(HELLO_MD5);
    }

    @Test
    @DisplayName("md5(InputStream)：大于缓冲区的内容也能算全")
    void md5LargeStream() {
        byte[] data = new byte[12_345];
        for (int i = 0; i < data.length; i++) {
            data[i] = (byte) ('a' + i % 26);
        }

        assertThat(DigestUtils.md5(new ByteArrayInputStream(data)))
                .isEqualTo(DigestUtils.md5(data))
                .hasSize(32);
    }

    @Test
    @DisplayName("md5(InputStream)：读取失败返回 null，不抛异常")
    void md5StreamFailure() {
        InputStream broken = new InputStream() {
            @Override
            public int read() throws IOException {
                throw new IOException("disk gone");
            }
        };

        assertThat(DigestUtils.md5(broken)).isNull();
    }

    @Test
    @DisplayName("sha1：字符串与字节数组一致，空串为标准值")
    void sha1() {
        assertThat(DigestUtils.sha1("hello")).isEqualTo(HELLO_SHA1);
        assertThat(DigestUtils.sha1("hello".getBytes(StandardCharsets.UTF_8))).isEqualTo(HELLO_SHA1);
        assertThat(DigestUtils.sha1("")).isEqualTo("da39a3ee5e6b4b0d3255bfef95601890afd80709");
    }
}
