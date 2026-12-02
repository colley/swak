package com.swak.test.autoconfigure;

import com.swak.license.api.License;
import com.swak.license.config.LicenseConfigService;
import com.swak.license.config.LicenseConfigurer;
import com.swak.license.config.LicenseRegistry;
import com.swak.license.config.SimpleLicenseConfigurer;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseConfig;
import com.swak.license.spi.config.LicenseMvcConfig;
import com.swak.license.spring.configuration.SwakLicenseAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.io.FileNotFoundException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * License 相关配置以使用方实现 LicenseConfigurer 为前提。
 */
class LicenseAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SwakLicenseAutoConfiguration.class));

    @Test
    @DisplayName("没有 LicenseConfigurer 时不装配任何 License 组件")
    void withoutConfigurer() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(LicenseConfig.class);
            assertThat(context).doesNotHaveBean(LicenseConfigService.class);
        });
    }

    @Test
    @DisplayName("存在 LicenseConfigurer 时装配 LicenseConfigService 与 LicenseConfig")
    void withConfigurer() {
        runner.withBean(LicenseConfigurer.class, SimpleLicenseConfigurer::new).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(LicenseConfigService.class);
            assertThat(context).hasSingleBean(LicenseConfig.class);
        });
    }

    @Test
    @DisplayName("LicenseConfig 的 subject / edition / 密码库 / 抛错开关全部来自配置器")
    void licenseConfigFollowsConfigurer() {
        SimpleLicenseConfigurer configurer = new SimpleLicenseConfigurer();
        configurer.setSubject("acme");
        configurer.setEdition("enterprise");
        configurer.setValidErrThrow(true);

        runner.withBean(LicenseConfigurer.class, () -> configurer).run(context -> {
            LicenseConfig config = context.getBean(LicenseConfig.class);

            assertThat(config.getSubject()).isEqualTo("acme");
            assertThat(config.getEdition()).isEqualTo("enterprise");
            assertThat(config.getStorePass()).isEqualTo(configurer.getStorePass());
            assertThat(config.isThrowErr()).isTrue();
        });
    }

    @Test
    @DisplayName("默认拦截 /** 并放行 /license/**")
    void defaultMvcPatterns() {
        runner.withBean(LicenseConfigurer.class, SimpleLicenseConfigurer::new).run(context -> {
            List<String> include = context.getBean(LicenseConfig.class).getLicenseMvcConfig().getIncludePatterns();
            List<String> exclude = context.getBean(LicenseConfig.class).getLicenseMvcConfig().getExcludePatterns();

            assertThat(include).containsExactly("/**");
            assertThat(exclude).containsExactlyInAnyOrder("/updated/**", "/license/**");
        });
    }

    @Test
    @DisplayName("自定义拦截规则生效，/license/** 仍然强制放行")
    void customMvcPatterns() {
        SimpleLicenseConfigurer configurer = new SimpleLicenseConfigurer();
        LicenseMvcConfig mvcConfig = new LicenseMvcConfig();
        mvcConfig.setIncludePatterns(Set.of("/api/**"));
        mvcConfig.setExcludePatterns(Set.of("/api/open/**"));
        configurer.setLicenseMvcConfig(mvcConfig);

        runner.withBean(LicenseConfigurer.class, () -> configurer).run(context -> {
            List<String> include = context.getBean(LicenseConfig.class).getLicenseMvcConfig().getIncludePatterns();
            List<String> exclude = context.getBean(LicenseConfig.class).getLicenseMvcConfig().getExcludePatterns();

            assertThat(include).containsExactly("/api/**");
            assertThat(exclude).containsExactlyInAnyOrder("/api/open/**", "/license/**");
        });
    }

    @Test
    @DisplayName("配置器没给 MVC 规则时回落到默认值")
    void mvcPatternsFallbackWhenNull() {
        SimpleLicenseConfigurer configurer = new SimpleLicenseConfigurer();
        configurer.setLicenseMvcConfig(null);

        runner.withBean(LicenseConfigurer.class, () -> configurer).run(context -> {
            List<String> include = context.getBean(LicenseConfig.class).getLicenseMvcConfig().getIncludePatterns();
            assertThat(include).containsExactly("/**");
        });
    }

    @Test
    @DisplayName("证书内容取自 LicenseConfigService")
    void licenseContentFromConfigService() {
        SimpleLicenseConfigurer configurer = new SimpleLicenseConfigurer();
        configurer.setLicenseDataId("acme-license");

        runner.withBean(LicenseConfigurer.class, () -> configurer)
                .withBean(LicenseConfigService.class, () -> new LicenseConfigService() {
                    @Override
                    public String getConfig(String dataId) {
                        return "license-content-of-" + dataId;
                    }

                    @Override
                    public String getConfig(String dataId, String group) {
                        return getConfig(dataId);
                    }
                })
                .run(context -> assertThat(read(context.getBean(LicenseConfig.class)))
                        .isEqualTo("license-content-of-acme-license"));
    }

    @Test
    @DisplayName("没配到证书内容时给出空流，而不是在打开时抛 NPE")
    void missingLicenseContentYieldsEmptyStream() {
        runner.withBean(LicenseConfigurer.class, SimpleLicenseConfigurer::new)
                .withBean(LicenseConfigService.class, () -> new LicenseConfigService() {
                    @Override
                    public String getConfig(String dataId) {
                        return null;
                    }

                    @Override
                    public String getConfig(String dataId, String group) {
                        return null;
                    }
                })
                .run(context -> assertThat(read(context.getBean(LicenseConfig.class))).isEmpty());
    }

    @Test
    @DisplayName("公钥库路径不存在时打开立即失败，便于启动阶段暴露配置错误")
    void missingPublicKeyFailsFast() {
        SimpleLicenseConfigurer configurer = new SimpleLicenseConfigurer();
        configurer.setPublicKeyPath("/license/not-exists.key");

        runner.withBean(LicenseConfigurer.class, () -> configurer).run(context -> {
            LicenseConfig config = context.getBean(LicenseConfig.class);
            assertThatThrownBy(() -> config.getPublicKeys().input().get()).isInstanceOf(FileNotFoundException.class);
        });
    }

    @Test
    @DisplayName("校验回调转发到容器里的 LicenseRegistry")
    void callbackDelegatesToRegistry() {
        License[] installed = new License[1];

        runner.withBean(LicenseConfigurer.class, SimpleLicenseConfigurer::new)
                .withBean(LicenseRegistry.class, () -> new LicenseRegistry() {
                    @Override
                    public void install(License license) {
                        installed[0] = license;
                    }
                })
                .run(context -> {
                    License license = new V4License();
                    context.getBean(LicenseConfig.class).getLicenseVerifyCallback().call(license);
                    assertThat(installed[0]).isSameAs(license);
                });
    }

    @Test
    @DisplayName("类路径有 Nacos 时一并装配远程证书适配器")
    void nacosAdapterWired() {
        runner.withBean(LicenseConfigurer.class, SimpleLicenseConfigurer::new).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(com.swak.license.nacos.NacosLicenseConfigAdapter.class);
        });
    }

    private static String read(LicenseConfig config) throws Exception {
        try (InputStream in = config.getLicense().input().get()) {
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
