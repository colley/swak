package com.swak.test.i18n;

import com.swak.i18n.LocaleCompositeResolver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContext;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 组合式 Locale 解析器：全部落在 request attribute 上。
 */
@DisplayName("LocaleCompositeResolver")
class LocaleCompositeResolverTest {

    @AfterEach
    void clear() {
        LocaleContextHolder.resetLocaleContext();
    }

    @Test
    @DisplayName("resolveLocale：参数 Lang 解析为 Locale 并写回属性")
    void resolveFromParam() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("Lang", "zh-CN");

        assertThat(resolver.resolveLocale(request)).isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME))
                .isEqualTo(new Locale("zh", "CN", ""));
        assertThat(request.getAttribute(LocaleCompositeResolver.LANG_REQUEST_ATTRIBUTE_NAME)).isEqualTo("zh-CN");
    }

    @Test
    @DisplayName("resolveLocale：无参数时用配置的默认 Locale，再回落请求 Locale")
    void resolveDefault() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addPreferredLocale(Locale.GERMANY);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.GERMANY);

        resolver.setDefaultLocale(Locale.ITALY);
        assertThat(resolver.resolveLocale(request)).isEqualTo(Locale.ITALY);
    }

    @Test
    @DisplayName("resolveLocaleContext：返回 SimpleLocaleContext")
    void resolveLocaleContext() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        resolver.setParamName("locale");
        assertThat(resolver.getParamName()).isEqualTo("locale");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("locale", "en-US");
        LocaleContext context = resolver.resolveLocaleContext(request);
        assertThat(context.getLocale()).isEqualTo(new Locale("en", "US", ""));
    }

    @Test
    @DisplayName("setLocaleContext：写入属性，null 上下文不改动已有值")
    void setLocaleContext() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        resolver.setLocaleContext(request, response, new org.springframework.context.i18n.SimpleLocaleContext(Locale.KOREA));
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isEqualTo(Locale.KOREA);
        assertThat(request.getAttribute(LocaleCompositeResolver.LANG_REQUEST_ATTRIBUTE_NAME)).isEqualTo("ko-KR");
        assertThat(LocaleContextHolder.getLocale()).isEqualTo(Locale.KOREA);

        resolver.setLocaleContext(request, response, null);
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isEqualTo(Locale.KOREA);
    }

    @Test
    @DisplayName("setLocale：Locale 转成 LocaleContext；null 时按清空处理")
    void setLocale() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        resolver.setLocale(request, response, Locale.JAPAN);
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isEqualTo(Locale.JAPAN);

        resolver.setLocale(request, response, null);
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isEqualTo(Locale.JAPAN);
    }

    @Test
    @DisplayName("setLocaleContext：缺少 response 直接报错")
    void requiresResponse() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        assertThatThrownBy(() -> resolver.setLocaleContext(new MockHttpServletRequest(), null,
                new org.springframework.context.i18n.SimpleLocaleContext(Locale.US)))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("HttpServletResponse is required");
    }
}
