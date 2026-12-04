package com.swak.test.license.spi;

import com.swak.license.api.License;
import com.swak.license.api.LicenseManagementException;
import com.swak.license.api.io.Source;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.config.LicenseVerifyService;
import com.swak.license.spi.config.LicenseVerifyServiceImpl;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 校验服务只是门面转发，重点是 reinstall 的「先卸再装」顺序。
 */
class LicenseVerifyServiceImplTest {

    private static Source source() {
        return () -> () -> null;
    }

    @Test
    @DisplayName("install / load / verify / uninstall 全部转发给 LicenseManager")
    void delegates() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        License license = new V4License();
        when(manager.install(any())).thenReturn(license);
        when(manager.load()).thenReturn(license);
        when(manager.verify()).thenReturn(license);

        LicenseVerifyService service = new LicenseVerifyServiceImpl(manager);
        assertThat(service.install(source())).isSameAs(license);
        assertThat(service.load()).isSameAs(license);
        assertThat(service.verify()).isSameAs(license);

        service.uninstall();
    }

    @Test
    @DisplayName("reinstall 先卸载再安装")
    void reinstall() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        License license = new V4License();
        when(manager.install(any())).thenReturn(license);

        LicenseVerifyService service = new LicenseVerifyServiceImpl(manager);
        assertThat(service.reinstall(source())).isSameAs(license);

        InOrder order = inOrder(manager);
        order.verify(manager).uninstall();
        order.verify(manager).install(any());
    }

    @Test
    @DisplayName("底层失败原样冒泡，不吞异常")
    void propagates() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.verify()).thenThrow(new LicenseManagementException(new IllegalStateException("no license")));

        LicenseVerifyService service = new LicenseVerifyServiceImpl(manager);
        org.assertj.core.api.Assertions.assertThatThrownBy(service::verify)
                .isInstanceOf(LicenseManagementException.class)
                .hasMessageContaining("no license");
    }
}
