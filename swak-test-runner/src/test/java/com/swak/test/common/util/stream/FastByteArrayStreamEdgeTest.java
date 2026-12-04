package com.swak.test.common.util.stream;

import com.swak.common.util.stream.FastByteArrayOutputStream;
import com.swak.common.util.stream.UpdateMessageDigestInputStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link FastByteArrayOutputStream} 的多 block 边界回归。
 * <p>
 * 关键点：只有**逐字节写入**才会产生「多余的 block」（批量写入会一次性分配足够大的块），
 * 因此这里的用例统一先逐字节写满，再验证跨 block 的写入、读取、skip 与摘要。
 */
@DisplayName("FastByteArrayOutputStream 多 block 边界")
class FastByteArrayStreamEdgeTest {

    private static final byte[] DATA = "0123456789".getBytes(StandardCharsets.US_ASCII);

    private static FastByteArrayOutputStream multiBlockStream() throws IOException {
        FastByteArrayOutputStream out = new FastByteArrayOutputStream(4);
        for (byte b : DATA) {
            out.write(b);
        }
        return out;
    }

    @Test
    @DisplayName("write(byte[],off,len)：已有 block 装不下时按 do-while 分段拷贝")
    void writeOverflowsExistingBlock() throws IOException {
        FastByteArrayOutputStream out = new FastByteArrayOutputStream(4);
        out.write('a');

        out.write("0123456789".getBytes(StandardCharsets.US_ASCII), 0, 10);

        assertThat(out.size()).isEqualTo(11);
        assertThat(new String(out.toByteArray(), StandardCharsets.US_ASCII)).isEqualTo("a0123456789");
    }

    @Test
    @DisplayName("writeTo：多 block 时除最后一块按 index 输出，其余整块输出")
    void writeToMultipleBlocks() throws IOException {
        FastByteArrayOutputStream out = multiBlockStream();
        ByteArrayOutputStream target = new ByteArrayOutputStream();

        out.writeTo(target);

        assertThat(new String(target.toByteArray(), StandardCharsets.US_ASCII)).isEqualTo("0123456789");
    }

    @Test
    @DisplayName("resize：空流上扩容只调 nextBlockSize，后续写入按新块大小分配")
    void resizeEmptyStream() throws IOException {
        FastByteArrayOutputStream out = new FastByteArrayOutputStream();
        out.resize(64);

        out.write(new byte[100]);

        assertThat(out.size()).isEqualTo(100);
        assertThat(out.toByteArray()).hasSize(100);
    }

    @Test
    @DisplayName("read(byte[],off,len)：跨 block 时逐个推进内部缓冲，读尽后连续返回 -1")
    void readAcrossBlocks() throws IOException {
        InputStream in = multiBlockStream().getInputStream();

        byte[] first = new byte[4];
        assertThat(in.read(first, 0, 4)).isEqualTo(4);
        assertThat(new String(first, StandardCharsets.US_ASCII)).isEqualTo("0123");

        byte[] second = new byte[4];
        assertThat(in.read(second, 0, 4)).isEqualTo(4);
        assertThat(new String(second, StandardCharsets.US_ASCII)).isEqualTo("4567");

        byte[] tail = new byte[8];
        assertThat(in.read(tail, 0, 8)).isEqualTo(2);
        assertThat(new String(tail, 0, 2, StandardCharsets.US_ASCII)).isEqualTo("89");

        assertThat(in.read(tail, 0, 8)).isEqualTo(-1);
        assertThat(in.read(tail)).isEqualTo(-1);
        assertThat(in.read()).isEqualTo(-1);
        assertThat(in.available()).isZero();
    }

    @Test
    @DisplayName("read()：单字节读取跨 block 后读尽返回 -1")
    void readSingleByteAcrossBlocks() throws IOException {
        InputStream in = multiBlockStream().getInputStream();

        StringBuilder sb = new StringBuilder();
        int b;
        while ((b = in.read()) != -1) {
            sb.append((char) b);
        }

        assertThat(sb.toString()).isEqualTo("0123456789");
        assertThat(in.read()).isEqualTo(-1);
        assertThat(in.read()).isEqualTo(-1);
    }

    @Test
    @DisplayName("updateMessageDigest(len)：len 跨 block 时摘要与整段一致")
    void messageDigestAcrossBlocks() throws Exception {
        FastByteArrayOutputStream out = multiBlockStream();

        MessageDigest expected = MessageDigest.getInstance("SHA-256");
        expected.update(DATA);
        byte[] expectedDigest = expected.digest();

        MessageDigest actual = MessageDigest.getInstance("SHA-256");
        UpdateMessageDigestInputStream in =
                (UpdateMessageDigestInputStream) out.getInputStream();
        in.updateMessageDigest(actual, DATA.length);

        assertThat(actual.digest()).isEqualTo(expectedDigest);
        assertThat(in.available()).isEqualTo(DATA.length);
    }

    @Test
    @DisplayName("skip：多 block 下跨块跳过并推进缓冲")
    void skipAcrossBlocks() throws IOException {
        InputStream in = multiBlockStream().getInputStream();

        assertThat(in.skip(3)).isEqualTo(3);
        assertThat(in.read()).isEqualTo('3');
        assertThat(in.skip(5)).isEqualTo(5);
        assertThat(in.read()).isEqualTo('9');
        assertThat(in.skip(1)).isZero();
    }
}
