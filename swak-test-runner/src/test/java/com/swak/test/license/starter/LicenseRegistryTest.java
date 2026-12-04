package com.swak.test.license.starter;

import com.swak.license.api.License;
import com.swak.license.config.LicenseRegistry;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseCheckExtra;
import com.swak.license.spi.config.LicenseVerifyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * LicenseRegistry 的默认实现是「直连 ThreadLocal 上下文」，
 * 使用方只需覆盖自己关心的方法，不该被迫实现全部四个。
 */
class LicenseRegistryTest {

    @AfterEach
    void tearDown() {
        LicenseVerifyContext.remove();
    }

    @Test
    @DisplayName("默认 install 是空实现，不抛异常")
    void defaultInstallIsNoop() {
        LicenseRegistry registry = new LicenseRegistry() {
        };
        assertThatCode(() -> registry.install(new V4License())).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("默认 getLicense / getLicenseExtra 直接读线程上下文")
    void defaultsReadContext() {
        License license = new V4License();
        LicenseVerifyContext.install(license);
        LicenseRegistry registry = new LicenseRegistry() {
        };

        assertThat(registry.getLicense()).isSameAs(license);
        assertThat(registry.getLicenseExtra()).isInstanceOf(LicenseCheckExtra.class);
    }

    @Test
    @DisplayName("默认 remove 清空线程上下文")
    void defaultRemoveClearsContext() {
        LicenseVerifyContext.install(new V4License());
        assertThat(LicenseVerifyContext.getLicenseContext()).isNotNull();

        new LicenseRegistry() {
        }.remove();

        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
    }
}
