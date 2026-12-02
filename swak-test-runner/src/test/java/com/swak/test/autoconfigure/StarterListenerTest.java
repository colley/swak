package com.swak.test.autoconfigure;

import com.swak.autoconfigure.event.SwakApplicationRunListener;
import com.swak.autoconfigure.event.SwakLogoApplicationListener;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.Banner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.bootstrap.DefaultBootstrapContext;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

/**
 * 两个启动期监听器：一个打 banner（每个 JVM 只打一次），一个把 Spring Boot 自带 banner 关掉。
 */
class StarterListenerTest {

    @Test
    @DisplayName("banner 文案包含版本信息与 pid")
    @SuppressWarnings("unchecked")
    void bannerText() {
        SwakLogoApplicationListener listener = new SwakLogoApplicationListener();
        String banner = ReflectionTestUtils.invokeMethod(listener, "buildBannerText", "4242");

        assertThat(banner).contains("Swak Framework", ":: Pid :: 4242", "by colley");
    }

    @Test
    @DisplayName("banner 每个 JVM 只输出一次：第二次直接返回")
    @SuppressWarnings("unchecked")
    void bannerPrintedOnce() {
        ReflectionTestUtils.setField(SwakLogoApplicationListener.class, "processed", new AtomicBoolean(false));
        SwakLogoApplicationListener listener = new SwakLogoApplicationListener();
        ApplicationEnvironmentPreparedEvent event = event();

        listener.onApplicationEvent(event);
        listener.onApplicationEvent(event);

        Object processed = ReflectionTestUtils.getField(SwakLogoApplicationListener.class, "processed");
        assertThat(processed).isInstanceOf(AtomicBoolean.class);
        assertThat(((AtomicBoolean) processed).get()).isTrue();
    }

    @Test
    @DisplayName("runListener 在环境准备阶段关闭 Spring Boot banner")
    void runListenerTurnsBannerOff() {
        SpringApplication application = mock(SpringApplication.class);
        SwakApplicationRunListener listener = new SwakApplicationRunListener(application, new String[0]);

        listener.environmentPrepared(new DefaultBootstrapContext(), new StandardEnvironment());

        verify(application, times(1)).setBannerMode(Banner.Mode.OFF);
        assertThat(listener.getOrder()).isEqualTo(2);
    }

    private static ApplicationEnvironmentPreparedEvent event() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().addFirst(
                new org.springframework.core.env.MapPropertySource("test", java.util.Map.of("pid", "4242")));
        return new ApplicationEnvironmentPreparedEvent(new DefaultBootstrapContext(),
                new SpringApplication(StarterListenerTest.class), new String[0], environment);
    }
}
