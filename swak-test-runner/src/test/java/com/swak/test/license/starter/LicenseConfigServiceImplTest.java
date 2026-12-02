package com.swak.test.license.starter;

import com.swak.license.config.LicenseConfigServiceImpl;
import com.swak.license.nacos.NacosLicenseConfigAdapter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 配置服务是「Nacos 优先、本地兜底」的两级取数：
 * 没有 Nacos 或 Nacos 里没配时，必须安静地回落到 swak.license.source。
 */
class LicenseConfigServiceImplTest {

    private static LicenseConfigServiceImpl service(String localSource, NacosLicenseConfigAdapter adapter) {
        LicenseConfigServiceImpl service = new LicenseConfigServiceImpl();
        ReflectionTestUtils.setField(service, "defaultLicenseSource", localSource);
        ReflectionTestUtils.setField(service, "nacosLicenseConfigAdapter", adapter);
        return service;
    }

    @Test
    @DisplayName("没有 Nacos 适配器时返回本地默认证书")
    void fallsBackToLocalSource() {
        assertThat(service("classpath:license/local.txt", null).getConfig("license"))
                .isEqualTo("classpath:license/local.txt");
    }

    @Test
    @DisplayName("Nacos 里有配置时以 Nacos 为准")
    void usesNacosWhenPresent() {
        NacosLicenseConfigAdapter adapter = mock(NacosLicenseConfigAdapter.class);
        when(adapter.getConfig("license", "DEFAULT_GROUP")).thenReturn("nacos-license");

        assertThat(service("local", adapter).getConfig("license")).isEqualTo("nacos-license");
    }

    @Test
    @DisplayName("Nacos 里没配时回落到本地默认值")
    void fallsBackWhenNacosReturnsNull() {
        NacosLicenseConfigAdapter adapter = mock(NacosLicenseConfigAdapter.class);
        when(adapter.getConfig(anyString(), anyString())).thenReturn(null);

        assertThat(service("local", adapter).getConfig("license")).isEqualTo("local");
    }

    @Test
    @DisplayName("单参 getConfig 使用默认分组")
    void singleArgUsesDefaultGroup() {
        NacosLicenseConfigAdapter adapter = mock(NacosLicenseConfigAdapter.class);
        when(adapter.getConfig("license", "DEFAULT_GROUP")).thenReturn("from-default-group");

        assertThat(service("local", adapter).getConfig("license")).isEqualTo("from-default-group");
        verify(adapter).getConfig("license", "DEFAULT_GROUP");
    }

    @Test
    @DisplayName("显式分组透传给适配器")
    void explicitGroupIsPassedThrough() {
        NacosLicenseConfigAdapter adapter = mock(NacosLicenseConfigAdapter.class);
        when(adapter.getConfig("license", "LICENSE_GROUP")).thenReturn("grouped");

        assertThat(service("local", adapter).getConfig("license", "LICENSE_GROUP")).isEqualTo("grouped");
    }
}
