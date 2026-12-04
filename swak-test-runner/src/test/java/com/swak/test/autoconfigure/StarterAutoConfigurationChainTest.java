package com.swak.test.autoconfigure;

import com.swak.autoconfigure.interceptor.SwakHttpInterceptor;
import com.swak.autoconfigure.spring.configuration.SwakAutoConfiguration;
import com.swak.core.environment.SystemEnvironmentConfigurable;
import com.swak.core.eventbus.EventBusConfig;
import com.swak.core.eventbus.EventHandlerAdapter;
import com.swak.core.support.SpringBeanFactory;
import com.swak.i18n.LocaleCompositeResolver;
import com.swak.i18n.LocaleI18nInterceptor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.autoconfigure.context.MessageSourceProperties;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.context.MessageSource;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.LocaleResolver;

import java.time.Duration;
import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 主装配链的细节：事件总线线程池、i18n 三个消息源、locale 解析器与请求拦截器
 * 在「业务方给了 SystemEnvironmentConfigurable」和「没给」两种情况下都要装配出来。
 */
class StarterAutoConfigurationChainTest {

    private final WebApplicationContextRunner runner = new WebApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(SwakAutoConfiguration.class))
            .withBean(jakarta.validation.Validator.class,
                    () -> jakarta.validation.Validation.buildDefaultValidatorFactory().getValidator());

    private static SystemEnvironmentConfigurable configurable() {
        SystemEnvironmentConfigurable configurable = mock(SystemEnvironmentConfigurable.class);
        when(configurable.getDefaultLocale()).thenReturn(Locale.CHINA);
        when(configurable.getLocaleParamName()).thenReturn("lang");
        when(configurable.getSystemAppCode()).thenReturn("app-x");
        when(configurable.getHeaderUserKey()).thenReturn("X-User");
        when(configurable.getTraceIdPre()).thenReturn("trc");
        when(configurable.getI18nBaseNames()).thenReturn(new String[]{"custom/messages"});
        when(configurable.getI18nDictNames()).thenReturn(new String[]{"custom/dict"});
        return configurable;
    }

    @Test
    @DisplayName("没有 EventBusConfig 时不装配事件总线线程池")
    void noEventBus() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(EventHandlerAdapter.class);
        });
    }

    @Test
    @DisplayName("有 EventBusConfig 时按配置建池")
    void withEventBus() {
        EventBusConfig config = new EventBusConfig();
        config.setCorePoolSize(3);
        config.setMaxPoolSize(6);
        config.setQueueCapacity(32);

        runner.withBean(EventBusConfig.class, () -> config).run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasSingleBean(EventHandlerAdapter.class);
        });
    }

    @Test
    @DisplayName("未提供 SystemEnvironmentConfigurable 时 i18n 三件套仍默认可装配")
    void i18nDefaults() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean("swakI18nMessageSource");
            assertThat(context).hasBean("i18nDictMessageSource");
            assertThat(context).hasBean("messageI18nSource");
            assertThat(context).hasBean("messageI18nDictSource");
            assertThat(context).getBean("swakLocaleResolver").isInstanceOf(LocaleCompositeResolver.class);
            assertThat(context).hasSingleBean(LocaleI18nInterceptor.class);
        });
    }

    @Test
    @DisplayName("提供 SystemEnvironmentConfigurable 后语言参数名与默认语言生效")
    void localeResolverUsesConfigurable() {
        runner.withBean(SystemEnvironmentConfigurable.class, StarterAutoConfigurationChainTest::configurable)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    LocaleResolver resolver = context.getBean("swakLocaleResolver", LocaleResolver.class);

                    MockHttpServletRequest withLang = new MockHttpServletRequest();
                    withLang.addParameter("lang", "en-US");
                    assertThat(resolver.resolveLocale(withLang)).isEqualTo(Locale.US);

                    MockHttpServletRequest withoutLang = new MockHttpServletRequest();
                    assertThat(resolver.resolveLocale(withoutLang)).isEqualTo(Locale.CHINA);
                });
    }

    @Test
    @DisplayName("请求拦截器采用配置里的应用编码与用户标识头")
    void httpInterceptorUsesConfigurable() {
        runner.withBean(SystemEnvironmentConfigurable.class, StarterAutoConfigurationChainTest::configurable)
                .run(context -> {
                    SwakHttpInterceptor interceptor = context.getBean(SwakHttpInterceptor.class);

                    assertThat(ReflectionTestUtils.getField(interceptor, "systemAppCode")).isEqualTo("app-x");
                    assertThat(ReflectionTestUtils.getField(interceptor, "userKey")).isEqualTo("X-User");
                    assertThat(ReflectionTestUtils.getField(interceptor, "traceIdPre")).isEqualTo("trc");
                });
    }

    @Test
    @DisplayName("没有配置时请求拦截器用默认值，系统编码为 __UNSET__")
    void httpInterceptorDefaults() {
        runner.run(context -> {
            SwakHttpInterceptor interceptor = context.getBean(SwakHttpInterceptor.class);

            assertThat(ReflectionTestUtils.getField(interceptor, "systemAppCode")).isEqualTo("__UNSET__");
            assertThat(ReflectionTestUtils.getField(interceptor, "userKey")).isEqualTo("userId");
        });
    }

    @Test
    @DisplayName("配置里的自定义 i18n 资源名会并入消息源")
    void customI18nBasenames() {
        runner.withBean(SystemEnvironmentConfigurable.class, StarterAutoConfigurationChainTest::configurable)
                .run(context -> {
                    MessageSource messageSource = context.getBean("swakI18nMessageSource", MessageSource.class);
                    assertThat(basenames(messageSource)).contains("custom/messages");

                    MessageSource dictSource = context.getBean("i18nDictMessageSource", MessageSource.class);
                    assertThat(basenames(dictSource)).contains("custom/dict");
                });
    }

    @Test
    @DisplayName("spring.messages 的属性会合并进消息源")
    void messageSourcePropertiesMerged() {
        MessageSourceProperties properties = new MessageSourceProperties();
        properties.setBasename(java.util.List.of("spring/messages, extra/messages"));
        properties.setCacheDuration(Duration.ofSeconds(30));
        properties.setAlwaysUseMessageFormat(true);
        properties.setFallbackToSystemLocale(false);
        properties.setUseCodeAsDefaultMessage(true);

        runner.withBean(MessageSourceProperties.class, () -> properties).run(context -> {
            MessageSource messageSource = context.getBean("swakI18nMessageSource", MessageSource.class);
            assertThat(basenames(messageSource)).contains("spring/messages", "extra/messages");
            assertThat(ReflectionTestUtils.getField(messageSource, "alwaysUseMessageFormat")).isEqualTo(true);
            assertThat(ReflectionTestUtils.getField(messageSource, "useCodeAsDefaultMessage")).isEqualTo(true);
        });
    }

    @Test
    @DisplayName("容器里已有 SpringBeanFactory 时不再重复注册")
    void springBeanFactoryBacksOff() {
        SpringBeanFactory existing = new SpringBeanFactory();

        runner.withBean(SpringBeanFactory.class, () -> existing).run(context ->
                assertThat(context.getBean(SpringBeanFactory.class)).isSameAs(existing));
    }

    @SuppressWarnings("unchecked")
    private static java.util.Set<String> basenames(MessageSource messageSource) {
        // Spring 6/7 用 basenameSet 保存；老版本叫 basenames
        Object value = ReflectionTestUtils.getField(messageSource, "basenameSet");
        if (value == null) {
            value = ReflectionTestUtils.getField(messageSource, "basenames");
        }
        if (value instanceof String[]) {
            return new java.util.LinkedHashSet<>(java.util.Arrays.asList((String[]) value));
        }
        if (value instanceof java.util.Collection) {
            return new java.util.LinkedHashSet<>((java.util.Collection<String>) value);
        }
        return java.util.Set.of();
    }
}
