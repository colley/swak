package com.swak.test.license.spi;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.swak.common.enums.BasicErrCode;
import com.swak.license.api.License;
import com.swak.license.api.LicenseManagementException;
import com.swak.license.api.LicenseValidationException;
import com.swak.license.core.spi.DefaultMessage;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.config.LicenseVerifyCallback;
import com.swak.license.spi.config.LicenseVerifyContext;
import com.swak.license.spi.filter.LicenseCheckInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 授权拦截器：放行时必须把证书装进上下文，拦截时必须回一个前端能识别的 JSON。
 */
class LicenseCheckInterceptorTest {

    @AfterEach
    void clearContext() {
        LicenseVerifyContext.remove();
    }

    private static License license() {
        V4License license = new V4License();
        license.setSubject("swak");
        return license;
    }

    @Test
    @DisplayName("校验通过：回调收到证书、上下文可直接取用")
    void pass() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        License license = license();
        when(manager.verify()).thenReturn(license);
        LicenseVerifyCallback callback = mock(LicenseVerifyCallback.class);

        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(manager);
        interceptor.setLicenseVerifyCallback(callback);

        assertThat(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()))
                .isTrue();
        verify(callback).call(license);
        assertThat(LicenseVerifyContext.getLicenseContext()).isSameAs(license);
    }

    @Test
    @DisplayName("没有回调时同样放行，不抛 NPE")
    void passWithoutCallback() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.verify()).thenReturn(license());
        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(manager);

        assertThat(interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object()))
                .isTrue();
    }

    @Test
    @DisplayName("证书校验失败：返回 605 与原样失败原因")
    void rejectOnValidationError() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.verify()).thenThrow(new LicenseValidationException(new DefaultMessage("证书已过期")));

        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(manager);

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(new MockHttpServletRequest(), response, new Object())).isFalse();
        assertThat(response.getCharacterEncoding()).isEqualToIgnoringCase("utf-8");
        assertThat(response.getContentType()).contains("json");

        JSONObject body = JSON.parseObject(response.getContentAsString());
        assertThat(body.getInteger("code")).isEqualTo(BasicErrCode.LICENSE_EXPIRED.getCode());
        assertThat(body.getString("msg")).isEqualTo("证书已过期");
    }

    @Test
    @DisplayName("其它异常：回落到默认授权失效提示")
    void rejectOnUnexpectedError() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.verify()).thenThrow(new LicenseManagementException(new IllegalStateException("keystore broken")));

        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(manager);

        MockHttpServletResponse response = new MockHttpServletResponse();
        assertThat(interceptor.preHandle(new MockHttpServletRequest(), response, new Object())).isFalse();

        JSONObject body = JSON.parseObject(response.getContentAsString());
        assertThat(body.getInteger("code")).isEqualTo(BasicErrCode.LICENSE_EXPIRED.getCode());
        assertThat(body.getString("msg")).isEqualTo(BasicErrCode.LICENSE_EXPIRED.getI18nMsg());
    }

    @Test
    @DisplayName("请求结束清理线程上下文与回调状态")
    void afterCompletion() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.verify()).thenReturn(license());
        LicenseVerifyCallback callback = mock(LicenseVerifyCallback.class);

        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(manager);
        interceptor.setLicenseVerifyCallback(callback);
        interceptor.preHandle(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object());

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        verify(callback).clear();
        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
    }

    @Test
    @DisplayName("没有回调时请求结束也不报错")
    void afterCompletionWithoutCallback() throws Exception {
        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(mock(LicenseManager.class));

        interceptor.afterCompletion(new MockHttpServletRequest(), new MockHttpServletResponse(), new Object(), null);

        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
    }
}
