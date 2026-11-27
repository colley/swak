package com.swak.test.autoconfigure;

import com.swak.core.web.SwakMvcPatterns;
import com.swak.license.api.License;
import com.swak.license.spi.config.LicenseConfig;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.config.LicenseVerifyCallback;
import com.swak.license.spi.config.LicenseVerifyService;
import com.swak.license.spi.event.LicenseCheckListener;
import com.swak.license.spi.filter.LicenseCheckInterceptor;
import com.swak.license.spi.spring.configuration.SwakLicenseSpiAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * SPI 自动装配以存在 {@link LicenseConfig} 为前提，且每个组件都允许使用方覆盖。
 */
class LicenseSpiAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SwakLicenseSpiAutoConfiguration.class));

    private static LicenseConfig licenseConfig() {
        LicenseConfig config = new LicenseConfig();
        config.setSubject("swak");
        config.setLicenseVerifyCallback(mock(LicenseVerifyCallback.class));
        config.setLicenseMvcConfig(new SwakMvcPatterns().addPathPatterns("/**"));
        return config;
    }

    @Test
    @DisplayName("没有 LicenseConfig 时什么也不装配")
    void withoutConfig() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(LicenseManager.class);
            assertThat(context).doesNotHaveBean(LicenseVerifyService.class);
            assertThat(context).doesNotHaveBean(LicenseCheckListener.class);
            assertThat(context).doesNotHaveBean(LicenseCheckInterceptor.class);
        });
    }

    @Test
    @DisplayName("存在 LicenseConfig 时装配四个组件，并把配置透传到拦截器")
    void withConfig() {
        runner.withBean("licenseConfig", LicenseConfig.class, LicenseSpiAutoConfigurationTest::licenseConfig)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(LicenseManager.class);
                    assertThat(context).hasSingleBean(LicenseVerifyService.class);
                    assertThat(context).hasSingleBean(LicenseCheckListener.class);
                    assertThat(context).hasSingleBean(LicenseCheckInterceptor.class);

                    LicenseCheckInterceptor interceptor = context.getBean(LicenseCheckInterceptor.class);
                    assertThat(interceptor.getSwakMvcPatterns().getIncludePatterns()).containsExactly("/**");

                    LicenseCheckListener listener = context.getBean(LicenseCheckListener.class);
                    // 上下文刷新会触发一次安装流程；本用例没有配置证书内容，失败后置位不再重试
                    assertThat(listener.isStart).isFalse();
                });
    }

    @Test
    @DisplayName("使用方自定义的 LicenseManager 不会被覆盖")
    void backOffOnCustomManager() {
        LicenseConfig config = licenseConfig();
        LicenseManager custom = mock(LicenseManager.class);
        when(custom.getLicenseConfig()).thenReturn(config);
        runner.withBean("licenseConfig", LicenseConfig.class, () -> config)
                .withBean("customLicenseManager", LicenseManager.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(LicenseManager.class)).isSameAs(custom);
                    // 其余组件仍然装配，且从自定义管理器取配置
                    assertThat(context).hasSingleBean(LicenseCheckInterceptor.class);
                });
    }

    @Test
    @DisplayName("使用方自定义校验服务时监听器复用该服务")
    void backOffOnCustomVerifyService() {
        LicenseVerifyService custom = new LicenseVerifyService() {
            @Override
            public License install(com.swak.license.api.io.Source source) {
                return null;
            }

            @Override
            public License load() {
                return null;
            }

            @Override
            public License verify() {
                return null;
            }

            @Override
            public void uninstall() {
            }

            @Override
            public License reinstall(com.swak.license.api.io.Source source) {
                return null;
            }
        };
        runner.withBean("licenseConfig", LicenseConfig.class, LicenseSpiAutoConfigurationTest::licenseConfig)
                .withBean("customVerifyService", LicenseVerifyService.class, () -> custom)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(LicenseVerifyService.class)).isSameAs(custom);
                    assertThat(context).hasSingleBean(LicenseCheckListener.class);
                });
    }
}
