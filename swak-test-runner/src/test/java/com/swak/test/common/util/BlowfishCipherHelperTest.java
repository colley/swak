package com.swak.test.common.util;

import com.swak.common.util.BlowfishCipherHelper;
import com.swak.common.util.StringPool;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link BlowfishCipherHelper} 走 Blowfish/CFB64/NoPadding。
 * <p>CFB 是流模式，所以<b>任意长度</b>的原文都能加解密，不需要补齐到 8 字节；
 * 输出是 url-safe base64，且不含换行（这一点曾经靠 {@code replaceAll("\r\n","")}
 * 手工兜底，根因在 Base64Util 的 MIME 分块，已在那边修掉）。</p>
 */
@DisplayName("Blowfish 加解密")
class BlowfishCipherHelperTest {

    private static final String KEY = "my-secret-key";

    private static final String ASCII = "12345678";

    /** 8 个汉字 = 24 字节。 */
    private static final String CHINESE = "测试内容测试内容";

    @Test
    @DisplayName("显式密钥：加解密可往返（ASCII）")
    void roundTripAscii() {
        String encrypted = BlowfishCipherHelper.encrypt(ASCII, KEY);

        assertThat(encrypted).isNotNull().isNotEqualTo(ASCII);
        assertThat(BlowfishCipherHelper.decrypt(encrypted, KEY)).isEqualTo(ASCII);
    }

    @Test
    @DisplayName("显式密钥：加解密可往返（UTF-8 多字节）")
    void roundTripChinese() {
        String encrypted = BlowfishCipherHelper.encrypt(CHINESE, KEY);

        assertThat(encrypted).isNotNull();
        assertThat(BlowfishCipherHelper.decrypt(encrypted, KEY)).isEqualTo(CHINESE);
    }

    @Test
    @DisplayName("CFB 是流模式，任意长度原文都能往返")
    void anyLengthRoundTrip() {
        for (String plain : new String[]{"a", "1234567", "123456789", "中文"}) {
            String encrypted = BlowfishCipherHelper.encrypt(plain, KEY);
            assertThat(encrypted).as("encrypt(%s)", plain).isNotNull();
            assertThat(BlowfishCipherHelper.decrypt(encrypted, KEY))
                    .as("decrypt of %s", plain).isEqualTo(plain);
        }
    }

    @Test
    @DisplayName("密文是 url-safe base64，不含换行")
    void cipherTextIsCleanBase64() {
        String encrypted = BlowfishCipherHelper.encrypt(CHINESE, KEY);

        assertThat(encrypted).doesNotContain("\r", "\n", "+", "/");
    }

    @Test
    @DisplayName("空串加密得到空串，解密空串得到 null")
    void blankInput() {
        assertThat(BlowfishCipherHelper.encrypt("", KEY)).isEmpty();

        assertThat(BlowfishCipherHelper.decrypt("", KEY)).isNull();
        assertThat(BlowfishCipherHelper.decrypt(null, KEY)).isNull();
    }

    @Test
    @DisplayName("默认密钥与显式传入 StringPool.KEY 完全等价（包括不含换行）")
    void defaultKeyIsStringPoolKey() {
        String withDefault = BlowfishCipherHelper.encrypt(ASCII);
        String withExplicit = BlowfishCipherHelper.encrypt(ASCII, StringPool.KEY);

        assertThat(withDefault).isEqualTo(withExplicit);
        assertThat(BlowfishCipherHelper.decrypt(withDefault)).isEqualTo(ASCII);
    }

    @Test
    @DisplayName("默认密钥解密非法输入不抛异常，返回 null")
    void defaultKeyDecryptGarbage() {
        assertThat(BlowfishCipherHelper.decrypt(null)).isNull();
        assertThat(BlowfishCipherHelper.decrypt("")).isNull();
    }

    @Test
    @DisplayName("同一个明文两次加密结果相同（零 IV，确定性）")
    void deterministic() {
        assertThat(BlowfishCipherHelper.encrypt(CHINESE, KEY))
                .isEqualTo(BlowfishCipherHelper.encrypt(CHINESE, KEY));
    }
}
