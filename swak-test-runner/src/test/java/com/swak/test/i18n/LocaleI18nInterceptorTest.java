package com.swak.test.i18n;

import com.swak.common.dto.RequestContext;
import com.swak.i18n.LocaleCompositeResolver;
import com.swak.i18n.LocaleI18nInterceptor;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.LocaleResolver;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 语言拦截器：解析 lang → 交给 LocaleResolver → 写入 RequestContext。
 */
@DisplayName("LocaleI18nInterceptor")
class LocaleI18nInterceptorTest {

    @AfterEach
    void clear() {
        RequestContext.removeContext();
    }

    @Test
    @DisplayName("命中 lang 时设置 Locale 并把语言写入请求上下文")
    void appliesLocale() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        LocaleI18nInterceptor interceptor = new LocaleI18nInterceptor(resolver);
        assertThat(interceptor.getParamName()).isEqualTo("Lang");
        assertThat(interceptor.isIgnoreInvalidLocale()).isTrue();
        assertThat(interceptor.priority()).isEqualTo(3);

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("Lang", "zh-CN");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertThat(interceptor.preHandle(request, response)).isTrue();
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME))
                .isEqualTo(new Locale("zh", "CN", ""));
        assertThat(RequestContext.getI18nLocale()).isEqualTo("zh-CN");
    }

    @Test
    @DisplayName("没有 lang 参数时完全不介入")
    void ignoresWhenNoLocale() {
        LocaleI18nInterceptor interceptor = new LocaleI18nInterceptor(new LocaleCompositeResolver());
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(interceptor.preHandle(request, new MockHttpServletResponse())).isTrue();
        assertThat(request.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isNull();
        assertThat(RequestContext.getI18nLocale()).isNull();
    }

    @Test
    @DisplayName("httpMethods 限定：不匹配的请求方法只记录语言、不改 Locale")
    void skipsUnmatchedHttpMethod() {
        LocaleCompositeResolver resolver = new LocaleCompositeResolver();
        LocaleI18nInterceptor interceptor = new LocaleI18nInterceptor(resolver);
        interceptor.setHttpMethods("POST", "PUT");
        assertThat(interceptor.getHttpMethods()).containsExactly("POST", "PUT");

        MockHttpServletRequest getRequest = new MockHttpServletRequest("GET", "/order");
        getRequest.addParameter("Lang", "en-US");
        interceptor.preHandle(getRequest, new MockHttpServletResponse());
        assertThat(getRequest.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME)).isNull();
        assertThat(RequestContext.getI18nLocale()).isEqualTo("en-US");

        MockHttpServletRequest postRequest = new MockHttpServletRequest("post", "/order");
        postRequest.addParameter("Lang", "en-US");
        interceptor.preHandle(postRequest, new MockHttpServletResponse());
        assertThat(postRequest.getAttribute(LocaleCompositeResolver.LOCALE_REQUEST_ATTRIBUTE_NAME))
                .isEqualTo(new Locale("en", "US", ""));
    }

    @Test
    @DisplayName("没有 LocaleResolver 时抛 IllegalStateException")
    void requiresLocaleResolver() {
        LocaleI18nInterceptor interceptor = new LocaleI18nInterceptor(null);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("Lang", "zh-CN");

        assertThatThrownBy(() -> interceptor.preHandle(request, new MockHttpServletResponse()))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("No LocaleResolver found");
    }

    @Test
    @DisplayName("非法 Locale：默认忽略，配置成不忽略时抛出")
    void invalidLocale() {
        LocaleResolver failing = new LocaleResolver() {
            @Override
            public Locale resolveLocale(HttpServletRequest request) {
                return Locale.ROOT;
            }

            @Override
            public void setLocale(HttpServletRequest request, HttpServletResponse response, Locale locale) {
                throw new IllegalArgumentException("unsupported locale");
            }
        };

        LocaleI18nInterceptor ignore = new LocaleI18nInterceptor(failing);
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("Lang", "??");
        assertThatCode(() -> ignore.preHandle(request, new MockHttpServletResponse())).doesNotThrowAnyException();

        LocaleI18nInterceptor strict = new LocaleI18nInterceptor(failing);
        strict.setIgnoreInvalidLocale(false);
        assertThatThrownBy(() -> strict.preHandle(request, new MockHttpServletResponse()))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessage("unsupported locale");
    }

    @Test
    @DisplayName("paramName 可自定义")
    void customParamName() {
        LocaleI18nInterceptor interceptor = new LocaleI18nInterceptor(new LocaleCompositeResolver());
        interceptor.setParamName("locale");
        assertThat(interceptor.getParamName()).isEqualTo("locale");

        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("locale", "ja-JP");
        interceptor.preHandle(request, new MockHttpServletResponse());
        assertThat(RequestContext.getI18nLocale()).isEqualTo("ja-JP");
    }
}
