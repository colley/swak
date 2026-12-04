package com.swak.test.license.spi;

import com.swak.license.api.License;
import com.swak.license.api.LicenseManagementException;
import com.swak.license.api.LicenseValidationException;
import com.swak.license.api.io.Source;
import com.swak.license.core.spi.DefaultMessage;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseConfig;
import com.swak.license.spi.config.LicenseRuntimeException;
import com.swak.license.spi.config.LicenseVerifyService;
import com.swak.license.spi.event.LicenseCheckListener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/**
 * 启动期安装证书：只跑一次；装配失败时是否中断启动由 {@code throwErr} 决定。
 */
class LicenseCheckListenerTest {

    private static Source licenseSource() {
        return () -> () -> new ByteArrayInputStream("license-key".getBytes());
    }

    private static LicenseCheckListener listener(LicenseVerifyService service, LicenseConfig config) {
        LicenseCheckListener listener = new LicenseCheckListener();
        listener.setLicenseVerifyService(service);
        listener.setLicenseConfig(config);
        return listener;
    }

    private static LicenseConfig config(boolean throwErr) {
        LicenseConfig config = new LicenseConfig();
        config.setSubject("swak");
        config.setLicense(licenseSource());
        config.setThrowErr(throwErr);
        return config;
    }

    @Test
    @DisplayName("安装成功只执行一次，重复刷新事件不再安装")
    void installOnce() throws Exception {
        LicenseVerifyService service = mock(LicenseVerifyService.class);
        when(service.install(any())).thenReturn(new V4License());
        LicenseCheckListener listener = listener(service, config(false));

        listener.onApplicationEvent(null);
        assertThat(listener.isStart).isFalse();
        listener.onApplicationEvent(null);

        verify(service, times(1)).install(any());
        verifyNoMoreInteractions(service);
    }

    @Test
    @DisplayName("校验失败且 throwErr=true 时中断启动")
    void validationFailureThrows() throws Exception {
        LicenseVerifyService service = mock(LicenseVerifyService.class);
        when(service.install(any())).thenThrow(new LicenseValidationException(new DefaultMessage("已过期")));
        LicenseCheckListener listener = listener(service, config(true));

        assertThatThrownBy(() -> listener.onApplicationEvent(null))
                .isInstanceOf(LicenseRuntimeException.class)
                .hasMessageContaining("已过期");
    }

    @Test
    @DisplayName("校验失败且 throwErr=false 时仅记录日志，继续启动")
    void validationFailureSwallowed() throws Exception {
        LicenseVerifyService service = mock(LicenseVerifyService.class);
        when(service.install(any())).thenThrow(new LicenseValidationException(new DefaultMessage("已过期")));
        LicenseCheckListener listener = listener(service, config(false));

        listener.onApplicationEvent(null);

        assertThat(listener.isStart).isFalse();
    }

    @Test
    @DisplayName("非校验类异常同样受 throwErr 控制")
    void unexpectedFailure() throws Exception {
        LicenseVerifyService service = mock(LicenseVerifyService.class);
        when(service.install(any())).thenThrow(new LicenseManagementException(new IllegalStateException("keystore broken")));

        assertThatThrownBy(() -> listener(service, config(true)).onApplicationEvent(null))
                .isInstanceOf(LicenseRuntimeException.class);

        LicenseCheckListener lenient = listener(service, config(false));
        lenient.onApplicationEvent(null);
        assertThat(lenient.isStart).isFalse();
    }

    @Test
    @DisplayName("没有配置证书内容时不会把启动打挂")
    void missingLicenseSource() {
        LicenseVerifyService service = mock(LicenseVerifyService.class);
        LicenseConfig config = config(false);
        config.setLicense(null);

        LicenseCheckListener listener = listener(service, config);
        listener.onApplicationEvent(null);

        assertThat(listener.isStart).isFalse();
    }
}
