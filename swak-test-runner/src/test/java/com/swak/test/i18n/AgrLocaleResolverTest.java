package com.swak.test.i18n;

import com.swak.i18n.RequestAgrLocaleResolver;
import com.swak.i18n.SessionAgrLocaleResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.context.i18n.SimpleLocaleContext;
import org.springframework.context.i18n.TimeZoneAwareLocaleContext;
import org.springframework.mock.web.MockHttpServletRequest;

import java.util.Locale;
import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 请求级 / 会话级 Locale 解析器。
 */
@DisplayName("AgrLocaleResolver 请求与会话解析")
class AgrLocaleResolverTest {

    @AfterEach
    void clear() {
        LocaleContextHolder.resetLocaleContext();
        LocaleContextHolder.setDefaultLocale(null);
    }

    // ------------------------------------------------------------ Request

    @Test
    @DisplayName("请求级：header/parameter 里的 lang 解析并写回请求属性")
    void requestResolveFromParam() {
        RequestAgrLocaleResolver resolver = new RequestAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("lang", "zh-CN");

        assertThat(resolver.resolveLocale(request)).isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LOCALE_REQ_ATTRIBUTE_NAME))
                .isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LANG_REQ_ATTRIBUTE_NAME)).isEqualTo("zh-CN");

        // 第二次解析命中已写入的属性，不再重复取值
        assertThat(resolver.resolveLocale(request)).isEqualTo(new Locale("zh", "CN", ""));
    }

    @Test
    @DisplayName("请求级：无 lang 时回落默认 Locale，未设默认则用请求 Locale")
    void requestDefaultLocale() {
        RequestAgrLocaleResolver resolver = new RequestAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.GERMANY);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.GERMANY);

        resolver.setDefaultLocale(Locale.ITALY);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.ITALY);
    }

    @Test
    @DisplayName("请求级：LocaleContext 携带时区，缺省时用配置的默认时区")
    void requestLocaleContext() {
        RequestAgrLocaleResolver resolver = new RequestAgrLocaleResolver();
        resolver.setDefaultTimeZone(TimeZone.getTimeZone("GMT+8"));
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("lang", "en-US");

        LocaleContext context = resolver.resolveLocaleContext(request);
        assertThat(context.getLocale()).isEqualTo(new Locale("en", "US", ""));
        assertThat(((TimeZoneAwareLocaleContext) context).getTimeZone())
                .isEqualTo(TimeZone.getTimeZone("GMT+8"));
    }

    @Test
    @DisplayName("请求级：setLocaleContext 写入请求属性，null 上下文则清空")
    void requestSetLocaleContext() {
        RequestAgrLocaleResolver resolver = new RequestAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();

        LocaleContext context = new SimpleLocaleContext(Locale.KOREA);
        resolver.setLocaleContext(request, null, context);
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LOCALE_REQ_ATTRIBUTE_NAME)).isEqualTo(Locale.KOREA);
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LANG_REQ_ATTRIBUTE_NAME)).isEqualTo("ko-KR");
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.KOREA);

        // 带时区的上下文会额外写入时区属性
        TimeZoneAwareLocaleContext tzContext = new TimeZoneAwareLocaleContext() {
            @Override
            public Locale getLocale() {
                return Locale.JAPAN;
            }

            @Override
            public TimeZone getTimeZone() {
                return TimeZone.getTimeZone("GMT+9");
            }
        };
        resolver.setLocaleContext(request, null, tzContext);
        assertThat(request.getAttribute(RequestAgrLocaleResolver.TIME_ZONE_REQ_ATTRIBUTE_NAME))
                .isEqualTo(TimeZone.getTimeZone("GMT+9"));

        resolver.setLocaleContext(request, null, null);
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LOCALE_REQ_ATTRIBUTE_NAME)).isNull();
        assertThat(request.getAttribute(RequestAgrLocaleResolver.LANG_REQ_ATTRIBUTE_NAME)).isNull();
    }

    @Test
    @DisplayName("请求级：属性名可自定义")
    void requestCustomAttributeName() {
        RequestAgrLocaleResolver resolver = new RequestAgrLocaleResolver();
        resolver.setLocaleAttributeName("my.locale");
        resolver.setTimeZoneAttributeName("my.zone");
        resolver.setLangAttributeName("my.lang");
        resolver.setParamName("locale");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("locale", "fr-FR");
        resolver.resolveLocale(request);
        assertThat(request.getAttribute("my.locale")).isEqualTo(new Locale("fr", "FR", ""));
        assertThat(request.getAttribute("my.lang")).isEqualTo("fr-FR");
    }

    // ------------------------------------------------------------ Session

    @Test
    @DisplayName("会话级：lang 写入 session，后续请求沿用")
    void sessionResolveFromParam() {
        SessionAgrLocaleResolver resolver = new SessionAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("lang", "zh-CN");

        assertThat(resolver.resolveLocale(request)).isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LOCALE_SESSION_ATTRIBUTE_NAME))
                .isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LANG_SESSION_ATTRIBUTE_NAME))
                .isEqualTo("zh-CN");
    }

    @Test
    @DisplayName("会话级：无 lang 时回落默认 Locale")
    void sessionDefaultLocale() {
        SessionAgrLocaleResolver resolver = new SessionAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.CANADA_FRENCH);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.CANADA_FRENCH);

        resolver.setDefaultLocale(Locale.UK);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.UK);
    }

    @Test
    @DisplayName("会话级：LocaleContext 的时区优先取 session，其次默认时区")
    void sessionLocaleContext() {
        SessionAgrLocaleResolver resolver = new SessionAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(SessionAgrLocaleResolver.LOCALE_SESSION_ATTRIBUTE_NAME, Locale.KOREA);
        request.getSession().setAttribute(SessionAgrLocaleResolver.TIME_ZONE_SESSION_ATTRIBUTE_NAME,
                TimeZone.getTimeZone("GMT+9"));

        LocaleContext context = resolver.resolveLocaleContext(request);
        assertThat(context.getLocale()).isEqualTo(Locale.KOREA);
        assertThat(((TimeZoneAwareLocaleContext) context).getTimeZone())
                .isEqualTo(TimeZone.getTimeZone("GMT+9"));

        MockHttpServletRequest empty = new MockHttpServletRequest();
        empty.getSession();
        assertThat(((TimeZoneAwareLocaleContext) resolver.resolveLocaleContext(empty)).getTimeZone()).isNull();
    }

    @Test
    @DisplayName("会话级：setLocaleContext 写入 session，null 上下文则清空")
    void sessionSetLocaleContext() {
        SessionAgrLocaleResolver resolver = new SessionAgrLocaleResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession();

        resolver.setLocaleContext(request, null, new SimpleLocaleContext(Locale.US));
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LOCALE_SESSION_ATTRIBUTE_NAME))
                .isEqualTo(Locale.US);
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LANG_SESSION_ATTRIBUTE_NAME))
                .isEqualTo("en-US");

        resolver.setLocaleContext(request, null, null);
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LOCALE_SESSION_ATTRIBUTE_NAME))
                .isNull();
        assertThat(request.getSession().getAttribute(SessionAgrLocaleResolver.LANG_SESSION_ATTRIBUTE_NAME))
                .isNull();
    }

    @Test
    @DisplayName("会话级：属性名可自定义")
    void sessionCustomAttributeName() {
        SessionAgrLocaleResolver resolver = new SessionAgrLocaleResolver();
        resolver.setLocaleAttributeName("my.locale");
        resolver.setTimeZoneAttributeName("my.zone");
        resolver.setLangAttributeName("my.lang");
        resolver.setParamName("locale");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("locale", "fr-FR");
        resolver.resolveLocale(request);
        assertThat(request.getSession().getAttribute("my.locale")).isEqualTo(new Locale("fr", "FR", ""));
        assertThat(request.getSession().getAttribute("my.lang")).isEqualTo("fr-FR");
    }
}
