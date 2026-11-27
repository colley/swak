package com.swak.test.i18n;

import com.swak.i18n.I18nLocaleContext;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link I18nLocaleContext} 的语言串解析与请求取值优先级。
 */
@DisplayName("I18nLocaleContext 语言解析")
class I18nLocaleContextTest {

    @AfterEach
    void clear() {
        LocaleContextHolder.resetLocaleContext();
        LocaleContextHolder.setDefaultLocale(null);
    }

    @Test
    @DisplayName("getLocale：下划线/中划线/单段/三段与空串")
    void parseLocaleString() {
        assertThat(I18nLocaleContext.getLocale("zh_CN")).isEqualTo(new Locale("zh", "CN", ""));
        assertThat(I18nLocaleContext.getLocale("zh-CN")).isEqualTo(new Locale("zh", "CN", ""));
        assertThat(I18nLocaleContext.getLocale("en")).isEqualTo(new Locale("en", "", ""));
        assertThat(I18nLocaleContext.getLocale("zh_CN_TW")).isEqualTo(new Locale("zh", "CN", "TW"));
        assertThat(I18nLocaleContext.getLocale("")).isNull();
        assertThat(I18nLocaleContext.getLocale(null)).isNull();
        // 分隔符被 StringUtils.split 吞掉后数组为空，按「无法解析」处理
        assertThat(I18nLocaleContext.getLocale("_")).isNull();
    }

    @Test
    @DisplayName("setLocale / setDefaultLocale：Locale 与 String 两种入参")
    void setLocaleVariants() {
        I18nLocaleContext.setLocale(Locale.JAPAN);
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.JAPAN);

        I18nLocaleContext.setLocale(Locale.FRANCE, true);
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.FRANCE);

        I18nLocaleContext.setLocale("ko_KR");
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(new Locale("ko", "KR", ""));

        I18nLocaleContext.setLocale("de-DE", true);
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(new Locale("de", "DE", ""));

        // 无法解析的串不会覆盖当前 locale
        I18nLocaleContext.setLocale("");
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(new Locale("de", "DE", ""));

        // 默认语言在无上下文绑定后生效
        I18nLocaleContext.setDefaultLocale(Locale.CANADA);
        LocaleContextHolder.resetLocaleContext();
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.CANADA);
        I18nLocaleContext.setDefaultLocale("it_IT");
        LocaleContextHolder.resetLocaleContext();
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(new Locale("it", "IT", ""));
        // 无法解析的串不会覆盖已有默认值
        I18nLocaleContext.setDefaultLocale("");
        LocaleContextHolder.resetLocaleContext();
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(new Locale("it", "IT", ""));
    }

    @Test
    @DisplayName("getLocaleLanguage：header 优先于 parameter，最后回落 cookie")
    void localeLanguageFromRequest() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("lang", "zh-CN");
        request.setParameter("lang", "en-US");
        request.setCookies(new Cookie("lang", "ja-JP"));
        assertThat(I18nLocaleContext.getLocaleLanguage(request, "lang")).isEqualTo("zh-CN");

        MockHttpServletRequest paramOnly = new MockHttpServletRequest();
        paramOnly.setParameter("lang", "en-US");
        paramOnly.setCookies(new Cookie("lang", "ja-JP"));
        assertThat(I18nLocaleContext.getLocaleLanguage(paramOnly, "lang")).isEqualTo("en-US");

        MockHttpServletRequest cookieOnly = new MockHttpServletRequest();
        cookieOnly.setCookies(new Cookie("lang", "ja-JP"));
        assertThat(I18nLocaleContext.getLocaleLanguage(cookieOnly, "lang")).isEqualTo("ja-JP");

        assertThat(I18nLocaleContext.getLocaleLanguage(new MockHttpServletRequest(), "lang")).isNull();
    }

    @Test
    @DisplayName("getLocale(paramName, function)：参数名大小写多种写法兜底")
    void localeByFunction() {
        MockHttpServletRequest exact = new MockHttpServletRequest();
        exact.addParameter("lang", "zh-CN");
        assertThat(I18nLocaleContext.getLocale("lang", exact::getParameter)).isEqualTo("zh-CN");

        // 只提供首字母大写形式，靠 capitalize 兜底命中
        MockHttpServletRequest capitalized = new MockHttpServletRequest();
        capitalized.addParameter("Lang", "zh-TW");
        assertThat(I18nLocaleContext.getLocale("lang", capitalized::getParameter)).isEqualTo("zh-TW");

        // 只提供全大写形式，靠 toUpperCase 兜底命中
        MockHttpServletRequest uppercase = new MockHttpServletRequest();
        uppercase.addParameter("LANG", "en-US");
        assertThat(I18nLocaleContext.getLocale("lang", uppercase::getParameter)).isEqualTo("en-US");

        assertThat(I18nLocaleContext.getLocale(null, uppercase::getParameter)).isNull();
        assertThat(I18nLocaleContext.getLocale("", uppercase::getParameter)).isNull();
        assertThat(I18nLocaleContext.getLocale("nope", uppercase::getParameter)).isNull();
    }

    @Test
    @DisplayName("parseLocaleValue：能解析出 Locale，取不到则 null")
    void parseLocaleValue() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("locale", "pt-BR");
        assertThat(I18nLocaleContext.parseLocaleValue(request, "locale"))
                .isEqualTo(new Locale("pt", "BR", ""));

        assertThat(I18nLocaleContext.parseLocaleValue(new MockHttpServletRequest(), "locale")).isNull();
    }

    @Test
    @DisplayName("getLocaleByCookie：无 cookie 返回 null")
    void localeByCookie() {
        MockHttpServletRequest request = new MockHttpServletRequest();
        assertThat(I18nLocaleContext.getLocaleByCookie(request, "lang")).isNull();
        request.setCookies(new Cookie("lang", "fr-FR"));
        assertThat(I18nLocaleContext.getLocaleByCookie(request, "lang")).isEqualTo("fr-FR");
    }
}
