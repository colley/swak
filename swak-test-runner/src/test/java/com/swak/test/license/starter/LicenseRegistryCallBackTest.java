package com.swak.test.license.starter;

import com.swak.license.api.License;
import com.swak.license.config.LicenseRegistry;
import com.swak.license.config.LicenseRegistryCallBack;
import com.swak.license.provider.V4License;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 回调把「证书安装/卸载」翻译成使用方 registry 上的动作；
 * 使用方没提供 registry 时必须是安静的空操作，不能影响证书安装流程。
 */
class LicenseRegistryCallBackTest {

    @Test
    @DisplayName("安装证书时转发给 registry.install")
    void callDelegatesToInstall() {
        AtomicReference<License> installed = new AtomicReference<>();
        LicenseRegistry registry = new LicenseRegistry() {
            @Override
            public void install(License license) {
                installed.set(license);
            }
        };
        License license = new V4License();

        new LicenseRegistryCallBack(registry).call(license);

        assertThat(installed.get()).isSameAs(license);
    }

    @Test
    @DisplayName("卸载证书时转发给 registry.remove")
    void clearDelegatesToRemove() {
        boolean[] removed = {false};
        LicenseRegistry registry = new LicenseRegistry() {
            @Override
            public void remove() {
                removed[0] = true;
            }
        };

        new LicenseRegistryCallBack(registry).clear();

        assertThat(removed[0]).isTrue();
    }

    @Test
    @DisplayName("没有 registry 时 call / clear 都是空操作")
    void nullRegistryIsSafe() {
        LicenseRegistryCallBack callback = new LicenseRegistryCallBack(null);

        callback.call(new V4License());
        callback.clear();
    }
}
