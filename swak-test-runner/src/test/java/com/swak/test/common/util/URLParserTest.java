package com.swak.test.common.util;

import com.swak.common.util.URLParser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link URLParser} 覆盖：URL 拆解、queryString 解析、参数增删改、重新拼装。
 * <p>该类在仓库内没有生产调用点，但对外是公开 API，行为要钉住。</p>
 */
@DisplayName("URLParser URL 拆解与拼装")
class URLParserTest {

    private static final String FULL = "https://pro.m.jd.com/mall/active/2r3jVWUAMR4VCjEf4KVQ9yGBdSy9/index.html"
            + "?wxAppName=kepler";

    @Test
    @DisplayName("fromURL 拆出 baseUrl / queryString / label")
    void fromUrlSplitsParts() {
        URLParser parser = URLParser.fromURL(FULL + "#chat");

        assertThat(parser.getBaseUrl())
                .isEqualTo("https://pro.m.jd.com/mall/active/2r3jVWUAMR4VCjEf4KVQ9yGBdSy9/index.html");
        assertThat(parser.compile().getParsedParams()).containsEntry("wxAppName", "kepler");
        assertThat(parser.toURL()).isEqualTo(FULL + "#chat");
    }

    @Test
    @DisplayName("没有 ? 时 baseUrl 就是整个 url，queryString 为空")
    void fromUrlWithoutQuery() {
        URLParser parser = URLParser.fromURL("http://a.com/path");

        assertThat(parser.getBaseUrl()).isEqualTo("http://a.com/path");
        assertThat(parser.getParsedParams()).isEmpty();
        assertThat(parser.toURL()).isEqualTo("http://a.com/path");
    }

    @Test
    @DisplayName("只有 # 没有 ? 时 label 正常拆出，baseUrl 不含 fragment")
    void fromUrlOnlyLabel() {
        URLParser parser = URLParser.fromURL("http://a.com/path#top");

        assertThat(parser.getBaseUrl()).isEqualTo("http://a.com/path");
        assertThat(parser.getParsedParams()).isEmpty();
        // 曾经这里会拼成 ".../path#top#top"
        assertThat(parser.toURL()).isEqualTo("http://a.com/path#top");
    }

    @Test
    @DisplayName("问号结尾不会产生空参数")
    void trailingQuestionMark() {
        URLParser parser = URLParser.fromURL("http://a.com/path?");

        assertThat(parser.getParsedParams()).isEmpty();
        assertThat(parser.toURL()).isEqualTo("http://a.com/path");
    }

    @Test
    @DisplayName("fromQueryString 拼装时不带路径，直接以 key=value 开头")
    void fromQueryString() {
        URLParser parser = URLParser.fromQueryString("a=1&b=2");

        assertThat(parser.compile().getParsedParams()).containsExactly(
                Map.entry("a", "1"), Map.entry("b", "2"));
        assertThat(parser.toURL()).isEqualTo("a=1&b=2");
    }

    @Test
    @DisplayName("重复 key 后者覆盖前者")
    void duplicateKeyLastWins() {
        URLParser parser = URLParser.fromQueryString("a=1&a=2");

        assertThat(parser.compile().getParsedParams()).containsOnly(Map.entry("a", "2"));
    }

    @Test
    @DisplayName("缺少 = 的片段被忽略，= 后为空则解析成空串")
    void malformedSegments() {
        URLParser parser = URLParser.fromQueryString("flag&a=&=v&b=2");

        assertThat(parser.compile().getParsedParams()).containsExactly(
                Map.entry("a", ""), Map.entry("", "v"), Map.entry("b", "2"));
    }

    @Test
    @DisplayName("compile 会做 URL 解码，toURL 再编码回去")
    void decodeOnCompile() {
        URLParser parser = URLParser.fromQueryString("q=%E4%B8%AD%E6%96%87&sp=a%20b");

        assertThat(parser.compile().getParsedParams())
                .containsEntry("q", "中文")
                .containsEntry("sp", "a b");
        assertThat(parser.toURL()).isEqualTo("q=%e4%b8%ad%e6%96%87&sp=a%20b");
    }

    @Test
    @DisplayName("compile 幂等：重复调用不再重新解析")
    void compileIsIdempotent() {
        URLParser parser = URLParser.fromQueryString("a=1");

        parser.compile();
        parser.setParameter("b", "2");

        // 第二次 compile 直接返回，不会把 b 冲掉
        assertThat(parser.compile().getParsedParams()).containsEntry("b", "2");
    }

    @Test
    @DisplayName("getParameter 未 compile 时自动解析，缺失参数返回 null")
    void getParameter() {
        URLParser parser = URLParser.fromQueryString("a=1&b=2");

        assertThat(parser.getParameter("a")).isEqualTo("1");
        assertThat(parser.getParameter("b")).isEqualTo("2");
        assertThat(parser.getParameter("missing")).isNull();
    }

    @Test
    @DisplayName("getParameter 返回的是解码后的值，与 compile 后的 Map 一致")
    void getParameterDecodes() {
        URLParser parser = URLParser.fromQueryString("q=%E4%B8%AD%E6%96%87");

        assertThat(parser.getParameter("q")).isEqualTo("中文");
    }

    @Test
    @DisplayName("getParameter 支持正则元字符作为参数名，不会误伤")
    void getParameterWithMetaCharacters() {
        URLParser parser = URLParser.fromQueryString("a.b=1");

        assertThat(parser.getParameter("a.b")).isEqualTo("1");
        assertThat(parser.getParameter("axb")).isNull();
    }

    @Test
    @DisplayName("setParameter 在未 compile 的实例上会先解析再写入")
    void setParameter() {
        URLParser parser = URLParser.fromQueryString("a=1");

        parser.setParameter("b", "2");

        assertThat(parser.getParsedParams()).containsEntry("a", "1").containsEntry("b", "2");
        assertThat(parser.toURL()).isEqualTo("a=1&b=2");
    }

    @Test
    @DisplayName("setParameter 覆盖已有值且保持原位置")
    void setParameterOverwrites() {
        URLParser parser = URLParser.fromQueryString("a=1&b=2");

        parser.setParameter("a", "9");

        assertThat(parser.toURL()).isEqualTo("a=9&b=2");
    }

    @Test
    @DisplayName("removeParameter 删除存在与不存在的 key 都不报错")
    void removeParameter() {
        URLParser parser = URLParser.fromQueryString("a=1&b=2");

        parser.removeParameter("a");
        parser.removeParameter("nope");

        assertThat(parser.getParsedParams()).containsOnly(Map.entry("b", "2"));
        assertThat(parser.toURL()).isEqualTo("b=2");
    }

    @Test
    @DisplayName("replaceBaseUrl / setBaseUrl 只改路径部分")
    void replaceBaseUrl() {
        URLParser parser = URLParser.fromURL(FULL);

        parser.replaceBaseUrl("/mall/", "/mini/");

        assertThat(parser.getBaseUrl()).isEqualTo(
                "https://pro.m.jd.com/mini/active/2r3jVWUAMR4VCjEf4KVQ9yGBdSy9/index.html");
        assertThat(parser.toURL()).startsWith("https://pro.m.jd.com/mini/active/");

        parser.setBaseUrl("http://b.com/x");
        assertThat(parser.toURL()).startsWith("http://b.com/x?");
    }

    @Test
    @DisplayName("useCharset 影响解码，非法编码被吞掉后参数被丢弃")
    void useCharset() {
        URLParser gbk = URLParser.fromQueryString("q=%D6%D0").useCharset("GBK");
        assertThat(gbk.getParameter("q")).isEqualTo("中");

        URLParser broken = URLParser.fromQueryString("q=1").useCharset("NoSuchCharset");
        assertThat(broken.getParsedParams()).isEmpty();
    }

    @Test
    @DisplayName("完整链路：解析 -> 改参数 -> 换路径 -> 拼装")
    void fullChain() {
        String url = URLParser.fromURL(FULL)
                .compile()
                .setParameter("q", "tweaked")
                .removeParameter("wxAppName")
                .replaceBaseUrl("/mall/", "/mini/")
                .toURL();

        assertThat(url).isEqualTo("https://pro.m.jd.com/mini/active/2r3jVWUAMR4VCjEf4KVQ9yGBdSy9"
                + "/index.html?q=tweaked");
    }
}
