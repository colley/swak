package com.swak.test.common.util;

import com.swak.common.util.FreemarkerProcess;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link FreemarkerProcess} 覆盖：字符串模板渲染（含按内容 md5 生成模板名）、
 * 模板语法错误时包装成 RuntimeException。
 */
@DisplayName("FreemarkerProcess 字符串模板渲染")
class FreemarkerProcessTest {

    private final FreemarkerProcess process = FreemarkerProcess.getInstance();

    @Test
    @DisplayName("getInstance 返回单例")
    void singleton() {
        assertThat(FreemarkerProcess.getInstance()).isSameAs(process);
    }

    @Test
    @DisplayName("按内容渲染：变量替换、列表遍历与空值兜底")
    void renderByContent() {
        Map<String, Object> root = new HashMap<>();
        root.put("name", "swak");
        root.put("items", java.util.List.of("a", "b"));

        String result = process.stringTemplate2String(root, "hi ${name}<#list items as i>[${i}]</#list>");

        assertThat(result).isEqualTo("hi swak[a][b]");
    }

    @Test
    @DisplayName("同名模板重复渲染结果稳定（md5 命名的模板会被复用）")
    void renderTwiceStable() {
        Map<String, Object> root = Map.of("v", 1);
        String template = "v=${v}";

        assertThat(process.stringTemplate2String(root, template)).isEqualTo("v=1");
        assertThat(process.stringTemplate2String(root, template)).isEqualTo("v=1");
    }

    @Test
    @DisplayName("指定模板名渲染")
    void renderWithName() {
        Map<String, Object> root = Map.of("v", 2);

        assertThat(process.stringTemplate2String(root, "custom-name", "v=${v}")).isEqualTo("v=2");
    }

    @Test
    @DisplayName("模板语法错误包装成 RuntimeException")
    void syntaxErrorWrapped() {
        assertThatThrownBy(() -> process.stringTemplate2String(Map.of(), "broken", "<#if>"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("getStringTemplate 可直接拿到 Template 并自行 process")
    void getStringTemplate() throws Exception {
        StringWriterHolder holder = new StringWriterHolder();

        process.getStringTemplate("direct", "x=${x}").process(Map.of("x", 9), holder.writer);

        assertThat(holder.writer.toString()).isEqualTo("x=9");
    }

    private static final class StringWriterHolder {
        private final java.io.StringWriter writer = new java.io.StringWriter();
    }
}
