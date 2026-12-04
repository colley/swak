package com.swak.test.license.spi;

import com.swak.core.web.SwakMvcPatterns;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.filter.LicenseCheckInterceptor;
import com.swak.license.spi.filter.LicenseMvcConfigurer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.config.annotation.InterceptorRegistration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 注册拦截器时的三种形态：没有拦截器、没有路径配置、有自定义路径。
 */
class LicenseMvcConfigurerTest {

    @SuppressWarnings("unchecked")
    private static List<InterceptorRegistration> registrations(InterceptorRegistry registry) {
        return (List<InterceptorRegistration>) ReflectionTestUtils.getField(registry, "registrations");
    }

    @Test
    @DisplayName("没有授权拦截器时不注册任何东西")
    void withoutInterceptor() {
        LicenseMvcConfigurer configurer = new LicenseMvcConfigurer();
        InterceptorRegistry registry = new InterceptorRegistry();

        configurer.addInterceptors(registry);

        assertThat(registrations(registry)).isEmpty();
    }

    @Test
    @DisplayName("拦截器没有路径配置时按默认全量注册")
    void withoutPatterns() {
        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(mock(LicenseManager.class));

        LicenseMvcConfigurer configurer = new LicenseMvcConfigurer();
        ReflectionTestUtils.setField(configurer, "licenseCheckInterceptor", interceptor);

        InterceptorRegistry registry = new InterceptorRegistry();
        configurer.addInterceptors(registry);

        List<InterceptorRegistration> registrations = registrations(registry);
        assertThat(registrations).hasSize(1);
        assertThat(ReflectionTestUtils.getField(registrations.get(0), "interceptor")).isSameAs(interceptor);
        assertThat(ReflectionTestUtils.getField(registrations.get(0), "includePatterns")).isNull();
        assertThat(ReflectionTestUtils.getField(registrations.get(0), "excludePatterns")).isNull();
    }

    @Test
    @DisplayName("自定义 include / exclude 会透传到注册项")
    void withPatterns() {
        LicenseCheckInterceptor interceptor = new LicenseCheckInterceptor();
        interceptor.setLicenseManager(mock(LicenseManager.class));
        interceptor.setSwakMvcPatterns(new SwakMvcPatterns()
                .addPathPatterns("/**")
                .excludePathPatterns("/license/**", "/actuator/**"));

        LicenseMvcConfigurer configurer = new LicenseMvcConfigurer();
        ReflectionTestUtils.setField(configurer, "licenseCheckInterceptor", interceptor);

        InterceptorRegistry registry = new InterceptorRegistry();
        configurer.addInterceptors(registry);

        InterceptorRegistration registration = registrations(registry).get(0);
        assertThat((List<String>) ReflectionTestUtils.getField(registration, "includePatterns"))
                .containsExactly("/**");
        assertThat((List<String>) ReflectionTestUtils.getField(registration, "excludePatterns"))
                .containsExactlyInAnyOrder("/license/**", "/actuator/**");
    }
}
