package com.swak.test.autoconfigure;

import com.swak.autoconfigure.config.AsyncConfigProperties;
import com.swak.autoconfigure.config.AsyncProperties;
import com.swak.autoconfigure.config.SwakAsyncConfigurer;
import com.swak.autoconfigure.resolver.ContextClosedThreadPoolHandler;
import com.swak.autoconfigure.spring.configuration.AsyncThreadPoolConfiguration;
import com.swak.common.exception.SwakException;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.lang.reflect.Method;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 异步线程池装配：默认值兜底、非法参数快速失败、上下文关闭时优雅停机。
 */
class StarterAsyncTest {

    // ---------------------------------------------------------------- 属性兜底

    @Test
    @DisplayName("AsyncProperties 默认 2 / 15 / 600")
    void asyncPropertiesDefaults() {
        AsyncProperties properties = new AsyncProperties();

        assertThat(properties.getCorePoolSize()).isEqualTo(2);
        assertThat(properties.getMaxPoolSize()).isEqualTo(15);
        assertThat(properties.getQueueCapacity()).isEqualTo(600);
    }

    @Test
    @DisplayName("非正数或空值一律回落默认值")
    void asyncPropertiesFallback() {
        AsyncProperties properties = new AsyncProperties();
        properties.setCorePoolSize(0);
        properties.setMaxPoolSize(-1);
        properties.setQueueCapacity(null);

        assertThat(properties.getCorePoolSize()).isEqualTo(2);
        assertThat(properties.getMaxPoolSize()).isEqualTo(15);
        assertThat(properties.getQueueCapacity()).isEqualTo(600);

        properties.setCorePoolSize(4);
        properties.setMaxPoolSize(8);
        properties.setQueueCapacity(32);
        assertThat(properties.getCorePoolSize()).isEqualTo(4);
        assertThat(properties.getMaxPoolSize()).isEqualTo(8);
        assertThat(properties.getQueueCapacity()).isEqualTo(32);
    }

    // ---------------------------------------------------------------- 线程池装配

    private static AsyncConfigProperties props(int core, int max, int queue) {
        return new AsyncConfigProperties() {
            @Override
            public Integer getCorePoolSize() {
                return core;
            }

            @Override
            public Integer getMaxPoolSize() {
                return max;
            }

            @Override
            public Integer getQueueCapacity() {
                return queue;
            }
        };
    }

    @Test
    @DisplayName("线程池的命名、队列与拒绝策略符合约定")
    void threadPoolSettings() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AsyncThreadPoolConfiguration.class))
                .withBean(AsyncConfigProperties.class, () -> props(3, 6, 64))
                .run(context -> {
                    ThreadPoolTaskExecutor executor =
                            context.getBean("swakAsyncTaskExecutor", ThreadPoolTaskExecutor.class);
                    assertThat(executor.getCorePoolSize()).isEqualTo(3);
                    assertThat(executor.getMaxPoolSize()).isEqualTo(6);
                    assertThat(executor.getThreadNamePrefix()).isEqualTo("SwakAsync-threadPool-");
                    assertThat(executor.getThreadPoolExecutor().getQueue().remainingCapacity()).isEqualTo(64);
                });
    }

    @Test
    @DisplayName("core 为负或 max 小于 core 时启动即失败")
    void invalidPoolSizeFailsFast() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AsyncThreadPoolConfiguration.class))
                .withBean(AsyncConfigProperties.class, () -> props(-1, 4, 8))
                .run(context -> assertThat(context).hasFailed());

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(AsyncThreadPoolConfiguration.class))
                .withBean(AsyncConfigProperties.class, () -> props(8, 4, 8))
                .run(context -> {
                    assertThat(context).hasFailed();
                    assertThat(context.getStartupFailure()).hasRootCauseInstanceOf(SwakException.class);
                });
    }

    // ---------------------------------------------------------------- 关闭钩子

    @Test
    @DisplayName("上下文关闭时线程池被 shutdown")
    void contextClosedShutsDownPool() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.initialize();
        ContextClosedThreadPoolHandler handler = new ContextClosedThreadPoolHandler();
        handler.setThreadPool(executor);

        handler.onApplicationEvent(null);

        assertThat(executor.getThreadPoolExecutor().isShutdown()).isTrue();
    }

    // ---------------------------------------------------------------- 异常处理

    @Test
    @DisplayName("异步任务未捕获异常只记日志，不再向外抛")
    void asyncUncaughtException() throws Exception {
        SwakAsyncConfigurer configurer = new SwakAsyncConfigurer(Runnable::run);
        Method method = StarterAsyncTest.class.getDeclaredMethod("asyncUncaughtException");

        assertThatCode(() -> configurer.getAsyncUncaughtExceptionHandler()
                .handleUncaughtException(new IllegalStateException("boom"), method, "a", 1)).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("默认构造的异常处理器也可用")
    void defaultExceptionHandler() {
        SwakAsyncConfigurer configurer = new SwakAsyncConfigurer(Runnable::run);

        assertThat(configurer.getAsyncExecutor()).isNotNull();
        assertThat(configurer.getAsyncUncaughtExceptionHandler()).isNotNull();
    }
}
