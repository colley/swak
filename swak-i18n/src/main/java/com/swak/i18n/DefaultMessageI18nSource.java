package com.swak.i18n;

import com.swak.common.i18n.MessageI18nSource;
import com.swak.common.util.StringPool;
import org.springframework.context.MessageSource;
import org.springframework.context.MessageSourceResolvable;
import org.springframework.context.NoSuchMessageException;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.lang.Nullable;

import java.util.Locale;

/**
 * @author colley.ma
 * @since 3.0.0
 */
public class DefaultMessageI18nSource implements MessageI18nSource {

    private MessageSource messageSource;

    private Locale defaultLocale;

    public DefaultMessageI18nSource(MessageSource messageSource,Locale defaultLocale) {
        this.messageSource = messageSource;
        this.defaultLocale = defaultLocale;
    }

    @Override
    public String getMessage(String code, @Nullable Object[] args, Locale locale) throws NoSuchMessageException {
        return messageSource.getMessage(code, args, locale);
    }

    @Override
    public String getMessage(MessageSourceResolvable resolvable, Locale locale) throws NoSuchMessageException {
        return messageSource.getMessage(resolvable, locale);
    }

    @Override
    public String getMessage(String code, Object... args) {
        return messageSource.getMessage(code, args, StringPool.EMPTY, resolveLocale());
    }

    @Override
    public String getMessage(String code, String defaultMessage) {
        return messageSource.getMessage(code, null, defaultMessage, resolveLocale());
    }

    @Override
    public String getMessage(String code, String defaultMessage, Object... args) {
        return messageSource.getMessage(code, args, defaultMessage, resolveLocale());
    }

    /**
     * 优先取当前线程绑定的语言；线程上没有绑定时使用配置的默认语言，最后回落 JVM 默认语言。
     */
    private Locale resolveLocale() {
        LocaleContext localeContext = LocaleContextHolder.getLocaleContext();
        Locale locale = localeContext == null ? null : localeContext.getLocale();
        if (locale == null) {
            locale = this.defaultLocale;
            if (locale != null) {
                I18nLocaleContext.setLocale(locale);
            }
        }
        return locale == null ? LocaleContextHolder.getLocale() : locale;
    }
}