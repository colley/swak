package com.swak.test.cache;

import com.swak.cache.queue.RedissonDelayedQueueManager;
import com.swak.cache.redis.SimpleRedisCacheProxy;
import com.swak.cache.spi.DelayedQueueManager;
import com.swak.cache.spring.configuration.DelayedQueueAutoConfiguration;
import com.swak.cache.spring.configuration.SwakRedisAutoConfiguration;
import com.swak.core.cache.DistributedCacheProxy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * extcache 的两个自动配置：{@link SwakRedisAutoConfiguration}（无 Redisson 的纯 Spring Data Redis 场景）
 * 与 {@link DelayedQueueAutoConfiguration}（有 Redisson 才装配延迟队列）。
 * <p>
 * 这两条是 Spring Data Redis 与 Redisson 二选一的开关，条件写错的表现是「两个都不生效」或「同类 Bean 冲突」，
 * 只能在容器级别验证，所以用 {@link ApplicationContextRunner} 而不是直接 new。
 */
@DisplayName("extcache 自动配置")
class ExtCacheAutoConfigurationTest {

    // ------------------------------------------------------------------ SwakRedisAutoConfiguration

    /**
     * 配置类上有 {@code @ConditionalOnMissingClass("org.redisson.Redisson")}，
     * 而本工程测试classpath 里就有 Redisson，所以这里必须把该类藏掉，模拟「只用 Spring Data Redis」。
     */
    private ApplicationContextRunner redisOnly() {
        return new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SwakRedisAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader(Redisson.class))
                .withPropertyValues("spring.redis.host=127.0.0.1")
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class));
    }

    @Test
    @DisplayName("没有 Redisson 且有 spring.redis.host 时装配模板与缓存代理")
    void redisAutoConfigurationCreatesBeans() {
        redisOnly().run(context -> {
            assertThat(context).hasNotFailed();

            RedisTemplate<?, ?> template = context.getBean("swakRedisTemplate", RedisTemplate.class);
            assertThat(template.getKeySerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getConnectionFactory()).isNotNull();

            assertThat(context).hasSingleBean(DistributedCacheProxy.class);
            assertThat(context.getBean(DistributedCacheProxy.class)).isInstanceOf(SimpleRedisCacheProxy.class);
        });
    }

    @Test
    @DisplayName("用户已定义缓存代理时不覆盖")
    void redisAutoConfigurationKeepsUserProxy() {
        DistributedCacheProxy existing = mock(DistributedCacheProxy.class);

        redisOnly().withBean(DistributedCacheProxy.class, () -> existing)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(DistributedCacheProxy.class)).isSameAs(existing);
                });
    }

    @Test
    @DisplayName("classpath 上存在 Redisson 时让位给 Redisson 配置")
    void redisAutoConfigurationSkippedWhenRedissonPresent() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SwakRedisAutoConfiguration.class))
                .withPropertyValues("spring.redis.host=127.0.0.1")
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("swakRedisTemplate");
                    assertThat(context).doesNotHaveBean(DistributedCacheProxy.class);
                });
    }

    @Test
    @DisplayName("未配置 spring.redis.host 时整类不装配")
    void redisAutoConfigurationSkippedWithoutHost() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(SwakRedisAutoConfiguration.class))
                .withClassLoader(new FilteredClassLoader(Redisson.class))
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DistributedCacheProxy.class);
                });
    }

    // ------------------------------------------------------------------ DelayedQueueAutoConfiguration

    @Test
    @DisplayName("存在 RedissonClient 时提供延迟队列管理器")
    void delayedQueueAutoConfigurationCreatesManager() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DelayedQueueAutoConfiguration.class))
                .withBean(RedissonClient.class, () -> mock(RedissonClient.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).hasSingleBean(DelayedQueueManager.class);
                    assertThat(context.getBean(DelayedQueueManager.class))
                            .isInstanceOf(RedissonDelayedQueueManager.class);
                });
    }

    @Test
    @DisplayName("用户已定义 DelayedQueueManager 时不覆盖")
    void delayedQueueAutoConfigurationKeepsUserManager() {
        DelayedQueueManager existing = mock(DelayedQueueManager.class);

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DelayedQueueAutoConfiguration.class))
                .withBean(RedissonClient.class, () -> mock(RedissonClient.class))
                .withBean(DelayedQueueManager.class, () -> existing)
                .run(context -> assertThat(context.getBean(DelayedQueueManager.class)).isSameAs(existing));
    }

    @Test
    @DisplayName("没有 RedissonClient 时整类不装配")
    void delayedQueueAutoConfigurationSkippedWithoutClient() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DelayedQueueAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean(DelayedQueueManager.class);
                });
    }

    @Test
    @DisplayName("未注册 SPI 实现时静态加载返回 null 而不是抛错")
    void delayedQueueManagerSpiLoadsNothing() {
        assertThat(DelayedQueueManager.getDelayedQueueManager()).isNull();
    }
}
