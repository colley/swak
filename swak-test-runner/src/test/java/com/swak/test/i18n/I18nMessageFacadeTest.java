package com.swak.test.i18n;

import com.swak.common.i18n.I18nDict;
import com.swak.common.i18n.I18nMessageFormat;
import com.swak.common.i18n.I18nMessageUtil;
import com.swak.common.i18n.MessageI18nSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.support.DefaultMessageSourceResolvable;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 静态门面 {@link I18nDict} / {@link I18nMessageUtil} 在「未装配消息源」与「已装配」两种状态下的行为，
 * 以及 {@link I18nMessageFormat} 的三种占位符识别。
 */
@DisplayName("i18n 静态门面与消息格式化")
class I18nMessageFacadeTest {

    @AfterEach
    void reset() {
        I18nDict.setMessageSource(null);
        I18nMessageUtil.setMessageSource(null);
    }

    // --------------------------------------------------------------- 未装配

    @Test
    @DisplayName("未装配消息源：按重载返回空串或默认消息，绝不抛异常")
    void withoutMessageSource() {
        assertThat(I18nDict.getMessage("k", (Object[]) null, Locale.US)).isEmpty();
        assertThat(I18nDict.getMessage("k", null, "fallback", Locale.US)).isEqualTo("fallback");
        assertThat(I18nDict.getMessage(new DefaultMessageSourceResolvable("k"), Locale.US)).isEmpty();
        assertThat(I18nDict.getMessage("k", new Object[]{"a"})).isEmpty();
        assertThat(I18nDict.getMessage("k", "fallback")).isEqualTo("fallback");
        assertThat(I18nDict.getMessage("k", "fallback", new Object[]{"arg"})).isEqualTo("fallback");
        assertThat(I18nDict.getMessage((Enum<?>) null, "fallback")).isEqualTo("fallback");
        assertThat(I18nDict.getMessage((Enum<?>) null, "fallback", "arg")).isEqualTo("fallback");

        assertThat(I18nMessageUtil.getMessage("k", (Object[]) null, Locale.US)).isEmpty();
        assertThat(I18nMessageUtil.getMessage(new DefaultMessageSourceResolvable("k"), Locale.US)).isEmpty();
        assertThat(I18nMessageUtil.getMessage("k", new Object[]{"a"})).isEmpty();
        assertThat(I18nMessageUtil.getMessage("k", "fallback")).isEqualTo("fallback");
        assertThat(I18nMessageUtil.getMessage("k", "fallback", new Object[]{"arg"})).isEqualTo("fallback");
        assertThat(I18nMessageUtil.getMessage((Enum<?>) null, "fallback")).isEqualTo("fallback");
        // 枚举为空时工具类会把参数套进默认消息
        assertThat(I18nMessageUtil.getMessage((Enum<?>) null, "hello {}", "world")).isEqualTo("hello world");
    }

    // --------------------------------------------------------------- 已装配

    @Test
    @DisplayName("装配消息源后各重载完整转发，空 code 直接返回默认值")
    void withMessageSource() {
        RecordingSource source = new RecordingSource();
        I18nDict.setMessageSource(source);
        I18nMessageUtil.setMessageSource(source);

        assertThat(I18nDict.getMessage("code.1", new Object[]{"a"}, Locale.US)).isEqualTo("MSG:code.1");
        assertThat(I18nDict.getMessage("code.2", null, "def", Locale.US)).isEqualTo("MSG:code.2");
        MessageSourceResolvable resolvable = new DefaultMessageSourceResolvable("code.3");
        assertThat(I18nDict.getMessage(resolvable, Locale.US)).isEqualTo("RESOLVABLE:code.3");
        assertThat(I18nDict.getMessage("code.4", new Object[]{"x"})).isEqualTo("MSG:code.4");
        assertThat(I18nDict.getMessage("code.5", "def")).isEqualTo("MSG:code.5");
        assertThat(I18nDict.getMessage("code.6", "def", new Object[]{"arg"})).isEqualTo("MSG:code.6");

        // 空 code 不查表
        assertThat(I18nDict.getMessage("", new Object[]{"x"})).isEmpty();
        assertThat(I18nDict.getMessage("", "def")).isEqualTo("def");
        assertThat(I18nDict.getMessage("", "def", new Object[]{"arg"})).isEqualTo("def");

        assertThat(I18nMessageUtil.getMessage("code.7", new Object[]{"a"}, Locale.US)).isEqualTo("MSG:code.7");
        assertThat(I18nMessageUtil.getMessage(resolvable, Locale.US)).isEqualTo("RESOLVABLE:code.3");
        assertThat(I18nMessageUtil.getMessage("code.8", new Object[]{"x"})).isEqualTo("MSG:code.8");
        assertThat(I18nMessageUtil.getMessage("code.9", "def")).isEqualTo("MSG:code.9");
        assertThat(I18nMessageUtil.getMessage("code.10", "def", new Object[]{"arg"})).isEqualTo("MSG:code.10");
        assertThat(I18nMessageUtil.getMessage("", "def")).isEqualTo("def");
        assertThat(I18nMessageUtil.getMessage("", "def", new Object[]{"arg"})).isEqualTo("def");
        assertThat(I18nMessageUtil.getMessage("", new Object[]{"a"})).isEmpty();

        assertThat(source.codes).contains("code.1", "code.10");
    }

    @Test
    @DisplayName("查不到消息时回落默认消息，而不是把异常抛给调用方")
    void missingMessage() {
        RecordingSource source = new RecordingSource();
        source.missing = true;
        I18nDict.setMessageSource(source);

        assertThat(I18nDict.getMessage("absent", null, "fallback", Locale.US)).isEqualTo("fallback");
        // 无默认值的重载仍然抛 NoSuchMessageException
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> I18nDict.getMessage("absent", (Object[]) null, Locale.US))
                .isInstanceOf(NoSuchMessageException.class);
    }

    @Test
    @DisplayName("枚举 key：类名 + 常量名，与生成器写入的 key 一致")
    void enumMessageKey() {
        assertThat(I18nDict.getMessageKey(Sample.SUCCESS)).isEqualTo(Sample.class.getName() + ".SUCCESS");
        assertThat(I18nMessageUtil.getMessageKey(Sample.SUCCESS)).isEqualTo(Sample.class.getName() + ".SUCCESS");

        RecordingSource source = new RecordingSource();
        I18nDict.setMessageSource(source);
        I18nMessageUtil.setMessageSource(source);
        assertThat(I18nDict.getMessage(Sample.SUCCESS, "def")).isEqualTo("MSG:" + Sample.class.getName() + ".SUCCESS");
        assertThat(I18nDict.getMessage(Sample.SUCCESS, "def", "arg"))
                .isEqualTo("MSG:" + Sample.class.getName() + ".SUCCESS");
        assertThat(I18nMessageUtil.getMessage(Sample.SUCCESS, "def", "a"))
                .isEqualTo("MSG:" + Sample.class.getName() + ".SUCCESS");
    }

    // --------------------------------------------------------------- 格式化

    @Test
    @DisplayName("I18nMessageFormat：无参原样返回，{0}/{}/%s 三种占位符都能识别")
    void messageFormat() {
        assertThat(I18nMessageFormat.format("plain")).isEqualTo("plain");
        assertThat(I18nMessageFormat.format("plain", (Object[]) null)).isEqualTo("plain");
        assertThat(I18nMessageFormat.format("{0} / {1}", "a", "b")).isEqualTo("a / b");
        assertThat(I18nMessageFormat.format("hello {}", "world")).isEqualTo("hello world");
        assertThat(I18nMessageFormat.format("%s-%s", "a", "b")).isEqualTo("a-b");
        // 没有任何占位符时原样返回
        assertThat(I18nMessageFormat.format("no placeholders", "ignored")).isEqualTo("no placeholders");
    }

    enum Sample {
        SUCCESS
    }

    /** 记录调用的假消息源。 */
    static class RecordingSource implements MessageI18nSource {

        private final List<String> codes = new ArrayList<>();

        private boolean missing;

        @Override
        public String getMessage(String code, Object[] args, Locale locale) throws NoSuchMessageException {
            codes.add(code);
            if (missing) {
                throw new NoSuchMessageException(code, locale);
            }
            return "MSG:" + code;
        }

        @Override
        public String getMessage(MessageSourceResolvable resolvable, Locale locale) throws NoSuchMessageException {
            if (missing) {
                throw new NoSuchMessageException("resolvable", locale);
            }
            return "RESOLVABLE:" + resolvable.getCodes()[0];
        }

        @Override
        public String getMessage(String code, Object... args) {
            codes.add(code);
            if (missing) {
                throw new NoSuchMessageException(code, Locale.getDefault());
            }
            return "MSG:" + code;
        }

        @Override
        public String getMessage(String code, String defaultMessage) {
            codes.add(code);
            return missing ? defaultMessage : "MSG:" + code;
        }

        @Override
        public String getMessage(String code, String defaultMessage, Object... args) {
            codes.add(code);
            return missing ? defaultMessage : "MSG:" + code;
        }
    }
}
