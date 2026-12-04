package com.swak.test.common.util;

import com.swak.common.util.PlaceholderUtils;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link PlaceholderUtils} 覆盖：{@code {key}} 占位符替换、{@code {encode_key}} 编码分支、
 * 未解析占位符与残缺括号的原样保留。
 */
@DisplayName("PlaceholderUtils 占位符替换")
class PlaceholderUtilsTest {

    @Test
    @DisplayName("text 为空或参数为空时原样返回")
    void passthrough() {
        assertThat(PlaceholderUtils.resolvePlaceholders(null, Map.of("k", "v"))).isNull();
        assertThat(PlaceholderUtils.resolvePlaceholders("", Map.of("k", "v"))).isEmpty();
        assertThat(PlaceholderUtils.resolvePlaceholders("hi {k}", Map.of())).isEqualTo("hi {k}");
        assertThat(PlaceholderUtils.resolvePlaceholders("hi {k}", null)).isEqualTo("hi {k}");
    }

    @Test
    @DisplayName("单占位符与多占位符替换")
    void replace() {
        Map<String, String> params = new HashMap<>();
        params.put("name", "swak");
        params.put("version", "2.4.2");

        assertThat(PlaceholderUtils.resolvePlaceholders("hello {name}", params)).isEqualTo("hello swak");
        assertThat(PlaceholderUtils.resolvePlaceholders("{name}-{version}", params)).isEqualTo("swak-2.4.2");
        assertThat(PlaceholderUtils.resolvePlaceholders("{name}{name}", params)).isEqualTo("swakswak");
        assertThat(PlaceholderUtils.resolvePlaceholders("no placeholder", params)).isEqualTo("no placeholder");
    }

    @Test
    @DisplayName("{encode_key} 对取到的值做 URI 编码")
    void encodePrefix() {
        Map<String, String> params = new HashMap<>();
        params.put("url", "https://a.com/p?x=1 2&y=你");

        String resolved = PlaceholderUtils.resolvePlaceholders("to={encode_url}", params);

        assertThat(resolved).isEqualTo("to=" + com.swak.common.util.URLBuilder.encodeURIComponent(params.get("url")));
        assertThat(resolved).contains("%20").doesNotContain(" ");
    }

    @Test
    @DisplayName("{encode_missing} 取不到值时不编码也不替换，原样保留")
    void encodeMissing() {
        Map<String, String> params = new HashMap<>();
        params.put("other", "v");

        assertThat(PlaceholderUtils.resolvePlaceholders("x={encode_missing}", params))
                .isEqualTo("x={encode_missing}");
    }

    @Test
    @DisplayName("未声明的占位符保持原样，不影响后续占位符解析")
    void unresolvedKeepsOriginal() {
        Map<String, String> params = new HashMap<>();
        params.put("b", "B");

        assertThat(PlaceholderUtils.resolvePlaceholders("{a}-{b}", params)).isEqualTo("{a}-B");
    }

    @Test
    @DisplayName("缺少右括号或只有左括号时原样返回")
    void unclosedPlaceholder() {
        Map<String, String> params = Map.of("a", "A");

        assertThat(PlaceholderUtils.resolvePlaceholders("{a", params)).isEqualTo("{a");
        assertThat(PlaceholderUtils.resolvePlaceholders("前缀{", params)).isEqualTo("前缀{");
    }

    @Test
    @DisplayName("值为空串时占位符被删掉，而不是停下来循环")
    void emptyValue() {
        Map<String, String> params = new HashMap<>();
        params.put("a", "");
        params.put("b", "B");

        assertThat(PlaceholderUtils.resolvePlaceholders("{a}{b}", params)).isEqualTo("B");
    }

    @Test
    @DisplayName("值里带 $ 与 \\ 时按字面量插入（不是正则替换）")
    void valueWithSpecialChars() {
        Map<String, String> params = new HashMap<>();
        params.put("v", "a$b\\c");

        assertThat(PlaceholderUtils.resolvePlaceholders("[{v}]", params)).isEqualTo("[a$b\\c]");
    }
}
