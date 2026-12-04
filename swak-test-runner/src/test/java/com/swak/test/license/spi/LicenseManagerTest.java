package com.swak.test.license.spi;

import com.swak.common.util.ObfuscatedString;
import com.swak.license.api.ConsumerLicenseManager;
import com.swak.license.api.License;
import com.swak.license.api.LicenseManagerParameters;
import com.swak.license.api.io.Source;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseConfig;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.config.LicenseVerifyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.ByteArrayInputStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@code LicenseManager} 是 SPI 门面：底层消费者管理器首次使用时才创建并缓存。
 * 密钥库夹具沿用 {@code license/swak-notary.p12}（PKCS12，别名 {@code swak}）。
 */
class LicenseManagerTest {

    private static final String KEYSTORE_PASSWORD = "Password123";

    @AfterEach
    void clear() {
        LicenseVerifyContext.remove();
    }

    private static Source keystore() {
        return () -> () -> new ClassPathResource("license/swak-notary.p12").getInputStream();
    }

    private static Source brokenKeystore() {
        return () -> () -> new ByteArrayInputStream("not-a-keystore".getBytes());
    }

    private static LicenseConfig config(Source publicKeys) {
        LicenseConfig config = new LicenseConfig();
        config.setSubject("swak");
        config.setEdition("standard");
        config.setStorePass(ObfuscatedString.array(KEYSTORE_PASSWORD));
        config.setPublicKeys(publicKeys);
        return config;
    }

    @Test
    @DisplayName("配置原样暴露，parameters 首次调用才创建底层管理器且之后复用")
    void lazyManager() {
        LicenseConfig config = config(keystore());
        LicenseManager manager = new LicenseManager(config);
        assertThat(manager.getLicenseConfig()).isSameAs(config);

        LicenseManagerParameters parameters = manager.parameters();
        assertThat(parameters).isNotNull();
        assertThat(parameters.context()).isNotNull();
        // 第二次走缓存，不再重新构建
        assertThat(manager.parameters().context()).isSameAs(parameters.context());
    }

    @Test
    @DisplayName("底层管理器透传 install / load / verify / uninstall")
    void delegates() throws Exception {
        ConsumerLicenseManager delegate = mock(ConsumerLicenseManager.class);
        LicenseManagerParameters parameters = mock(LicenseManagerParameters.class);
        License license = new V4License();
        when(delegate.parameters()).thenReturn(parameters);
        when(delegate.install(any())).thenReturn(license);
        when(delegate.load()).thenReturn(license);
        when(delegate.verify()).thenReturn(license);

        LicenseManager manager = new LicenseManager(config(keystore()));
        ReflectionTestUtils.setField(manager, "_manager", delegate);

        assertThat(manager.parameters()).isSameAs(parameters);
        assertThat(manager.install(keystore())).isSameAs(license);
        assertThat(manager.load()).isSameAs(license);
        assertThat(manager.verify()).isSameAs(license);

        manager.uninstall();
        verify(delegate).uninstall();
        // uninstall 之后必须清线程上下文，否则残留证书会跟着线程池跑
        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
    }

    @Test
    @DisplayName("未安装证书时 load / verify 快速失败，不会返回 null 让调用方误判")
    void failsWhenNothingInstalled() {
        LicenseManager manager = new LicenseManager(config(keystore()));

        assertThat(catchThrowable(manager::load)).isNotNull();
        assertThat(catchThrowable(manager::verify)).isNotNull();
    }

    @Test
    @DisplayName("安装损坏的证书时抛异常，且不会污染线程上下文")
    void failsOnBrokenLicenseSource() {
        LicenseManager manager = new LicenseManager(config(keystore()));

        assertThat(catchThrowable(() -> manager.install(brokenKeystore()))).isNotNull();
        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
    }
}
