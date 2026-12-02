package com.swak.test.license.starter;

import com.swak.common.util.NetUtils;
import com.swak.core.support.SpringBeanFactory;
import com.swak.license.api.License;
import com.swak.license.api.LicenseValidationException;
import com.swak.license.config.LicenseContextHolder;
import com.swak.license.config.LicenseRegistry;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseCheckExtra;
import com.swak.license.spi.config.LicenseVerifyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Field;
import java.lang.reflect.UndeclaredThrowableException;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;

/**
 * LicenseContextHolder 是使用方做 IP/MAC 绑定的唯一入口：
 * 取证书时优先问 Spring 里的 LicenseRegistry，取不到才回落线程上下文；
 * 比对时必须容忍证书里没有扩展信息、地址大小写不一致这类现实情况。
 */
class LicenseContextHolderTest {

    private GenericApplicationContext context;

    @AfterEach
    void tearDown() {
        LicenseVerifyContext.remove();
        if (context != null) {
            context.close();
            context = null;
        }
        setSpringContext(null);
    }

    /**
     * ApplicationContextUtil 是私有静态内部类，测试里要显式清空才能模拟「没有 Spring 上下文」。
     */
    private static void setSpringContext(ApplicationContext ctx) {
        try {
            Class<?> type = Class.forName("com.swak.core.support.SpringBeanFactory$ApplicationContextUtil");
            Field field = type.getDeclaredField("applicationContext");
            field.setAccessible(true);
            field.set(null, ctx);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("无法重置 SpringBeanFactory 上下文", e);
        }
    }

    private void startContext(LicenseRegistry registry) {
        context = new GenericApplicationContext();
        context.registerBean(LicenseRegistry.class, () -> registry);
        context.refresh();
        new SpringBeanFactory().setApplicationContext(context);
    }

    private static License licenseWith(Map<String, Object> extra) {
        V4License license = new V4License();
        license.setSubject("fdcStandard");
        license.setExtra(extra);
        return license;
    }

    private static Map<String, Object> extra(String key, String... values) {
        Map<String, Object> extra = new HashMap<>();
        extra.put(key, Arrays.asList(values));
        return extra;
    }

    @Test
    @DisplayName("没有 Spring 上下文时回落到线程上下文里的证书")
    void fallsBackWithoutSpringContext() {
        setSpringContext(null);
        License license = licenseWith(Collections.emptyMap());
        LicenseVerifyContext.install(license);

        assertThat(LicenseContextHolder.getLicense()).isSameAs(license);
        assertThat(LicenseContextHolder.getLicenseExtra()).isNotNull();
    }

    @Test
    @DisplayName("容器里有 LicenseRegistry 但没装证书时回落到线程上下文")
    void fallsBackWhenRegistryHasNoLicense() {
        startContext(new LicenseRegistry() {
        });
        License license = licenseWith(Collections.emptyMap());
        LicenseVerifyContext.install(license);

        assertThat(LicenseContextHolder.getLicense()).isSameAs(license);
    }

    @Test
    @DisplayName("LicenseRegistry 里的证书优先于线程上下文")
    void registryWins() {
        License registryLicense = licenseWith(Collections.emptyMap());
        LicenseCheckExtra registryExtra = new LicenseCheckExtra();
        registryExtra.put("ipAddress", Collections.singletonList("127.0.0.1"));
        startContext(new LicenseRegistry() {
            @Override
            public License getLicense() {
                return registryLicense;
            }

            @Override
            public LicenseCheckExtra getLicenseExtra() {
                return registryExtra;
            }
        });
        LicenseVerifyContext.install(licenseWith(Collections.emptyMap()));

        assertThat(LicenseContextHolder.getLicense()).isSameAs(registryLicense);
        assertThat(LicenseContextHolder.getLicenseExtra()).isSameAs(registryExtra);
    }

    @Test
    @DisplayName("未安装证书时三种校验都抛授权过期，且不把 null 往调用方传")
    void validateWithoutLicense() {
        setSpringContext(null);
        LicenseVerifyContext.remove();

        assertThatThrownBy(LicenseContextHolder::validateIp).isInstanceOf(LicenseValidationException.class);
        assertThatThrownBy(LicenseContextHolder::validateMac).isInstanceOf(LicenseValidationException.class);
        assertThatThrownBy(LicenseContextHolder::validateMacIp).isInstanceOf(LicenseValidationException.class);
    }

    @Test
    @DisplayName("证书没带扩展信息时视为不做 IP/MAC 绑定")
    void noConstraintWhenExtraAbsent() {
        setSpringContext(null);
        LicenseVerifyContext.install(licenseWith(Collections.emptyMap()));

        assertThatCode(LicenseContextHolder::validateIp).doesNotThrowAnyException();
        assertThatCode(LicenseContextHolder::validateMac).doesNotThrowAnyException();
        assertThatCode(LicenseContextHolder::validateMacIp).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("IP 与主板一致时通过校验")
    void ipMatches() {
        List<String> ips = NetUtils.getIpAddress();
        Assumptions.assumeFalse(ips.isEmpty(), "本机没有可用网卡地址");
        setSpringContext(null);
        LicenseVerifyContext.install(licenseWith(extra("ipAddress", ips.get(0).toUpperCase())));

        assertThatCode(LicenseContextHolder::validateIp).doesNotThrowAnyException();
        assertThatCode(LicenseContextHolder::validateMacIp).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("IP 不在本机网卡列表时抛校验失败并带上证书")
    void ipMismatch() {
        setSpringContext(null);
        License license = licenseWith(extra("ipAddress", "10.255.255.254"));
        LicenseVerifyContext.install(license);

        assertThatThrownBy(LicenseContextHolder::validateIp)
                .isInstanceOf(LicenseValidationException.class)
                .satisfies(e -> assertThat(((LicenseValidationException) e).getLicense()).isSameAs(license));
        assertThatThrownBy(LicenseContextHolder::validateMacIp).isInstanceOf(LicenseValidationException.class);
    }

    @Test
    @DisplayName("MAC 大小写不一致也算匹配")
    void macMatchesIgnoringCase() {
        List<String> macs = NetUtils.getMacAddress();
        Assumptions.assumeFalse(macs.isEmpty(), "本机没有可读网卡 MAC");
        setSpringContext(null);
        LicenseVerifyContext.install(licenseWith(extra("macAddress", " " + macs.get(0).toLowerCase() + " ")));

        assertThatCode(LicenseContextHolder::validateMac).doesNotThrowAnyException();
        assertThatCode(LicenseContextHolder::validateMacIp).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("MAC 不匹配时抛校验失败")
    void macMismatch() {
        setSpringContext(null);
        LicenseVerifyContext.install(licenseWith(extra("macAddress", "FF-FF-FF-FF-FF-FF")));

        assertThatThrownBy(LicenseContextHolder::validateMac)
                .isInstanceOf(LicenseValidationException.class);
        assertThatThrownBy(LicenseContextHolder::validateMacIp).isInstanceOf(LicenseValidationException.class);
    }

    @Test
    @DisplayName("显式传入 null 扩展信息时回落到线程上下文，而不是抛 NPE")
    void nullExtraFallsBackToContext() {
        setSpringContext(null);
        License license = licenseWith(extra("ipAddress", "10.255.255.254"));
        LicenseVerifyContext.install(license);

        // 校验异常是受检异常，ReflectionTestUtils 会包一层 UndeclaredThrowableException
        Throwable thrown = catchThrowable(() -> ReflectionTestUtils.invokeMethod(LicenseContextHolder.class, "validateIp", license, null));
        assertThat(thrown).isInstanceOf(UndeclaredThrowableException.class);
        assertThat(thrown.getCause()).isInstanceOf(LicenseValidationException.class);
    }

    @Test
    @DisplayName("上下文里也没有扩展信息时按无约束处理")
    void nullExtraWithoutContextExtra() {
        setSpringContext(null);
        License license = licenseWith(null);
        LicenseVerifyContext.getContext().setLicense(license);
        LicenseVerifyContext.getContext().setLicenseExtra(null);

        assertThatCode(() -> ReflectionTestUtils.invokeMethod(LicenseContextHolder.class, "validateIp", license, null))
                .doesNotThrowAnyException();
    }
}
