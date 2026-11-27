package com.swak.test.license.spi;

import com.swak.license.api.License;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseConfig;
import com.swak.license.spi.config.LicenseVerifyCallback;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * SPI 的默认值是使用方不配置时唯一的安全网：默认版本号、默认校验器、默认回调清理。
 */
class LicenseConfigDefaultsTest {

    @Test
    @DisplayName("未指定版本时使用 standard")
    void defaultEdition() {
        assertThat(new LicenseConfig().getEdition()).isEqualTo("standard");
    }

    @Test
    @DisplayName("默认校验器对任何证书都放行")
    void defaultValidation() {
        License license = new V4License();
        assertThatCode(() -> new LicenseConfig().getValidation().validate(license)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("回调默认的 clear 是空实现，实现方只需关心 call")
    void defaultCallbackClear() {
        LicenseVerifyCallback callback = license -> {
        };
        assertThatCode(callback::clear).doesNotThrowAnyException();
    }
}
