package com.swak.test.i18n;

import com.swak.i18n.DefaultMessageI18nSource;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.support.DefaultMessageSourceResolvable;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DefaultMessageI18nSource} 的转发与默认语言兜底。
 */
@DisplayName("DefaultMessageI18nSource")
class DefaultMessageI18nSourceTest {

    @AfterEach
    void clear() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("显式 Locale 的重载原样转发")
    void delegatesExplicitLocale() {
        RecordingMessageSource source = new RecordingMessageSource();
        DefaultMessageI18nSource i18n = new DefaultMessageI18nSource(source, Locale.JAPAN);

        assertThat(i18n.getMessage("code", new Object[]{"a"}, Locale.US)).isEqualTo("code|a");
        assertThat(source.locale).isEqualTo(Locale.US);

        MessageSourceResolvable resolvable = new DefaultMessageSourceResolvable("resolvable");
        assertThat(i18n.getMessage(resolvable, Locale.UK)).isEqualTo("resolvable");
        assertThat(source.locale).isEqualTo(Locale.UK);
    }

    @Test
    @DisplayName("无 Locale 的重载沿用当前上下文语言，并完整传递参数")
    void usesContextLocaleAndKeepsArgs() {
        RecordingMessageSource source = new RecordingMessageSource();
        DefaultMessageI18nSource i18n = new DefaultMessageI18nSource(source, Locale.JAPAN);
        LocaleContextHolder.setLocale(Locale.CANADA);

        // 可变参数重载：参数必须原样传给底层 MessageSource（曾经被丢成 null）
        assertThat(i18n.getMessage("code", new Object[]{"arg"})).isEqualTo("code|arg");
        assertThat(source.locale).isEqualTo(Locale.CANADA);

        assertThat(i18n.getMessage("code", "default")).isEqualTo("code|default");
        assertThat(source.locale).isEqualTo(Locale.CANADA);
    }

    @Test
    @DisplayName("没有 LocaleContext 时使用配置的默认语言")
    void defaultLocaleFallback() {
        LocaleContextHolder.resetLocaleContext();
        RecordingMessageSource source = new RecordingMessageSource();
        DefaultMessageI18nSource i18n = new DefaultMessageI18nSource(source, Locale.JAPAN);

        i18n.getMessage("code", new Object[]{"a"});
        assertThat(source.locale).isEqualTo(Locale.JAPAN);
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.JAPAN);
    }

    @Test
    @DisplayName("未配置默认语言时回落到 JVM 默认语言")
    void noDefaultLocale() {
        LocaleContextHolder.resetLocaleContext();
        RecordingMessageSource source = new RecordingMessageSource();
        DefaultMessageI18nSource i18n = new DefaultMessageI18nSource(source, null);

        i18n.getMessage("code", "default");
        assertThat(source.locale).isEqualTo(Locale.getDefault());
    }

    /** 记录最后一次调用的 Locale，并回显参数个数。 */
    static class RecordingMessageSource implements MessageSource {

        private Locale locale;

        @Override
        public String getMessage(String code, Object[] args, String defaultMessage, Locale locale) {
            this.locale = locale;
            return args == null ? "code|default" : code + "|" + args[0];
        }

        @Override
        public String getMessage(String code, Object[] args, Locale locale) throws NoSuchMessageException {
            this.locale = locale;
            return args == null ? "code|null" : code + "|" + args[0];
        }

        @Override
        public String getMessage(MessageSourceResolvable resolvable, Locale locale) throws NoSuchMessageException {
            this.locale = locale;
            return resolvable.getCodes()[0];
        }
    }
}
