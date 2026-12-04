package com.swak.test.autoconfigure;

import com.swak.autoconfigure.config.SwakMvcConfigurerSupport;
import com.swak.autoconfigure.config.SwakWebMvcConfigurer;
import com.swak.autoconfigure.interceptor.SwakCompositeInterceptor;
import com.swak.autoconfigure.spring.configuration.SwakDelegatingMvcConfiguration;
import com.swak.core.web.SwakMvcConfigurer;
import freemarker.template.Configuration;
import freemarker.template.utility.XmlEscape;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.format.FormatterRegistry;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.HandlerMethodReturnValueHandler;
import org.springframework.web.servlet.HandlerExceptionResolver;
import org.springframework.web.servlet.config.annotation.AsyncSupportConfigurer;
import org.springframework.web.servlet.config.annotation.ContentNegotiationConfigurer;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.DefaultServletHandlerConfigurer;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.PathMatchConfigurer;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.ViewResolverRegistry;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * MVC 装配链：框架不直接实现 WebMvcConfigurer，而是把所有 {@link SwakMvcConfigurer}
 * 收起来统一转发，业务方只需要实现自己关心的那几个方法。
 */
class StarterMvcConfigurerTest {

    /** 记录被调用了哪些方法，用来验证「转发不漏方法」。 */
    static class RecordingConfigurer implements SwakMvcConfigurer {
        final List<String> calls = new ArrayList<>();

        @Override
        public void configurePathMatch(PathMatchConfigurer configurer) {
            calls.add("configurePathMatch");
        }

        @Override
        public void configureContentNegotiation(ContentNegotiationConfigurer configurer) {
            calls.add("configureContentNegotiation");
        }

        @Override
        public void configureAsyncSupport(AsyncSupportConfigurer configurer) {
            calls.add("configureAsyncSupport");
        }

        @Override
        public void configureDefaultServletHandling(DefaultServletHandlerConfigurer configurer) {
            calls.add("configureDefaultServletHandling");
        }

        @Override
        public void addFormatters(FormatterRegistry registry) {
            calls.add("addFormatters");
        }

        @Override
        public void addInterceptors(InterceptorRegistry registry) {
            calls.add("addInterceptors");
        }

        @Override
        public void addResourceHandlers(ResourceHandlerRegistry registry) {
            calls.add("addResourceHandlers");
        }

        @Override
        public void addCorsMappings(CorsRegistry registry) {
            calls.add("addCorsMappings");
        }

        @Override
        public void addViewControllers(ViewControllerRegistry registry) {
            calls.add("addViewControllers");
        }

        @Override
        public void configureViewResolvers(ViewResolverRegistry registry) {
            calls.add("configureViewResolvers");
        }

        @Override
        public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
            calls.add("addArgumentResolvers");
        }

        @Override
        public void addReturnValueHandlers(List<HandlerMethodReturnValueHandler> handlers) {
            calls.add("addReturnValueHandlers");
        }

        @Override
        public void configureMessageConverters(List<HttpMessageConverter<?>> converters) {
            calls.add("configureMessageConverters");
        }

        @Override
        public void extendMessageConverters(List<HttpMessageConverter<?>> converters) {
            calls.add("extendMessageConverters");
        }

        @Override
        public void configureHandlerExceptionResolvers(List<HandlerExceptionResolver> resolvers) {
            calls.add("configureHandlerExceptionResolvers");
        }

        @Override
        public void extendHandlerExceptionResolvers(List<HandlerExceptionResolver> resolvers) {
            calls.add("extendHandlerExceptionResolvers");
        }
    }

    private static final List<String> ALL_METHODS = Arrays.asList(
            "configurePathMatch", "configureContentNegotiation", "configureAsyncSupport",
            "configureDefaultServletHandling", "addFormatters", "addInterceptors", "addResourceHandlers",
            "addCorsMappings", "addViewControllers", "configureViewResolvers", "addArgumentResolvers",
            "addReturnValueHandlers", "configureMessageConverters", "extendMessageConverters",
            "configureHandlerExceptionResolvers", "extendHandlerExceptionResolvers");

    private static void invokeAll(org.springframework.web.servlet.config.annotation.WebMvcConfigurer configurer) {
        configurer.configurePathMatch(null);
        configurer.configureContentNegotiation(null);
        configurer.configureAsyncSupport(null);
        configurer.configureDefaultServletHandling(null);
        configurer.addFormatters(null);
        configurer.addInterceptors(null);
        configurer.addResourceHandlers(null);
        configurer.addCorsMappings(null);
        configurer.addViewControllers(null);
        configurer.configureViewResolvers(null);
        configurer.addArgumentResolvers(null);
        configurer.addReturnValueHandlers(null);
        configurer.configureMessageConverters((java.util.List<HttpMessageConverter<?>>) null);
        configurer.extendMessageConverters(null);
        configurer.configureHandlerExceptionResolvers(null);
        configurer.extendHandlerExceptionResolvers(null);
    }

    private RecordingConfigurer configurer;

    @AfterEach
    void tearDown() {
        configurer = null;
    }

    @Test
    @DisplayName("SwakMvcConfigurerSupport 把 16 个回调全部转发给业务配置器")
    void supportDelegatesEverything() {
        configurer = new RecordingConfigurer();
        SwakMvcConfigurerSupport support = new SwakMvcConfigurerSupport() {
        };
        support.setConfigurers(Collections.singletonList(configurer));

        invokeAll(support);

        assertThat(configurer.calls).containsExactlyElementsOf(ALL_METHODS);
    }

    @Test
    @DisplayName("SwakMvcConfigurerSupport 没有业务配置器时是安全的空实现")
    void supportWithoutConfigurers() {
        SwakMvcConfigurerSupport support = new SwakMvcConfigurerSupport() {
        };
        support.setConfigurers(null);
        support.setConfigurers(Collections.emptyList());

        invokeAll(support);
    }

    @Test
    @DisplayName("SwakDelegatingMvcConfiguration 同样转发全部回调")
    void delegatingConfigurationDelegatesEverything() {
        configurer = new RecordingConfigurer();
        SwakDelegatingMvcConfiguration configuration = new SwakDelegatingMvcConfiguration();
        configuration.setConfigurers(Collections.singletonList(configurer));

        invokeAll(configuration);

        assertThat(configurer.calls).containsExactlyElementsOf(ALL_METHODS);
    }

    @Test
    @DisplayName("没有 SwakCompositeInterceptor 时不注册拦截器")
    void webMvcConfigurerWithoutComposite() {
        SwakWebMvcConfigurer webMvcConfigurer = new SwakWebMvcConfigurer();
        InterceptorRegistry registry = new InterceptorRegistry();

        webMvcConfigurer.addInterceptors(registry);

        assertThat(interceptors(registry)).isEmpty();
    }

    @Test
    @DisplayName("有 SwakCompositeInterceptor 时注册到所有路径")
    void webMvcConfigurerRegistersComposite() {
        SwakWebMvcConfigurer webMvcConfigurer = new SwakWebMvcConfigurer();
        ReflectionTestUtils.setField(webMvcConfigurer, "swakCompositeInterceptor", new SwakCompositeInterceptor());
        InterceptorRegistry registry = new InterceptorRegistry();

        webMvcConfigurer.addInterceptors(registry);

        assertThat(interceptors(registry)).hasSize(1);
    }

    @SuppressWarnings("unchecked")
    private static List<Object> interceptors(InterceptorRegistry registry) {
        // Spring 7 把内部列表改名为 registrations
        return (List<Object>) ReflectionTestUtils.getField(registry, "registrations");
    }

    @Test
    @DisplayName("freemarker 与 servletContext 都在时注入 ctx / xml_escape 共享变量")
    void viewResolverSharesVariables() throws Exception {
        Configuration configuration = new Configuration(Configuration.VERSION_2_3_32);
        MockServletContext servletContext = new MockServletContext();
        servletContext.setContextPath("/demo");
        SwakWebMvcConfigurer webMvcConfigurer = new SwakWebMvcConfigurer();
        ReflectionTestUtils.setField(webMvcConfigurer, "configuration", configuration);
        ReflectionTestUtils.setField(webMvcConfigurer, "servletContext", servletContext);

        webMvcConfigurer.configureViewResolvers(null);

        assertThat(configuration.getSharedVariable("ctx").toString()).isEqualTo("/demo");
        assertThat(configuration.getSharedVariable("xml_escape")).isInstanceOf(XmlEscape.class);
    }

    @Test
    @DisplayName("缺 freemarker 或 servletContext 时静默跳过")
    void viewResolverWithoutDependencies() {
        SwakWebMvcConfigurer webMvcConfigurer = new SwakWebMvcConfigurer();

        webMvcConfigurer.configureViewResolvers(null);
    }
}
