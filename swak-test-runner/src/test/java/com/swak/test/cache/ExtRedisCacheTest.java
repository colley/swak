package com.swak.test.cache;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import com.swak.cache.redis.ExtRedisCache;
import com.swak.core.cache.DistributedCacheProxy;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.cache.Cache.ValueRetrievalException;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Redis 单级缓存适配器：{@link ExtRedisCache}。
 * <p>
 * 它把 Spring 的 Cache 语义翻译成 {@link DistributedCacheProxy} 调用，是 {@code @ExtCacheable}
 * 落到 Redis 的最后一环。用 mock 代理即可覆盖，不需要真 Redis。
 */
@DisplayName("Redis 单级缓存")
class ExtRedisCacheTest {

    private static final String CACHE_NAME = "r-cache";

    private DistributedCacheProxy proxy;

    @BeforeEach
    void setUp() {
        proxy = mock(DistributedCacheProxy.class);
    }

    @Test
    @DisplayName("构造参数校验：名称与代理都不能为空")
    void constructorValidation() {
        assertThatThrownBy(() -> new ExtRedisCache(CACHE_NAME, null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("DistributedCacheProxy is required");

        assertThatThrownBy(() -> new ExtRedisCache(null, proxy))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("name is required");
    }

    @Test
    @DisplayName("名称与原生缓存直接透出代理")
    void metadata() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);
        assertThat(cache.getName()).isEqualTo(CACHE_NAME);
        assertThat(cache.getNativeCache()).isSameAs(proxy);
        assertThat(cache.isAllowNullValues()).isTrue();

        ExtRedisCache strict = new ExtRedisCache(CACHE_NAME, proxy, -1, false);
        assertThat(strict.isAllowNullValues()).isFalse();
    }

    @Test
    @DisplayName("get 命中时包装成 ValueWrapper，未命中返回 null")
    void get() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);

        when(proxy.getObject("hit")).thenReturn("v");
        assertThat(cache.get("hit").get()).isEqualTo("v");

        assertThat(cache.get("miss")).isNull();

        when(proxy.getObject("typed")).thenReturn(42);
        assertThat(cache.get("typed", Integer.class)).isEqualTo(42);
        assertThat(cache.get("typed", Object.class)).isEqualTo(42);
    }

    @Test
    @DisplayName("未配置过期时间走不带 TTL 的写入")
    void putWithoutTimeout() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);

        cache.put("k", "v");

        verify(proxy).setObject("k", "v");
        verify(proxy, never()).setObject("k", "v", -1, TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("配置过期时间后按秒写入 TTL")
    void putWithTimeout() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy, 60);
        cache.put("k", "v");
        verify(proxy).setObject("k", "v", 60, TimeUnit.SECONDS);

        // setEntryTimeout 允许运行期改写 TTL；非正数视为不过期
        cache.setEntryTimeout(0);
        cache.put("k2", "v2");
        verify(proxy).setObject("k2", "v2");
    }

    @Test
    @DisplayName("evict 删除单个 key，clear 是空实现（避免误清整个库）")
    void evictAndClear() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);

        cache.evict("k");
        verify(proxy).delete("k");

        // 通配符 key 只影响日志文案，删除动作一致
        Logger logger = (Logger) LoggerFactory.getLogger(ExtRedisCache.class);
        Level previous = logger.getLevel();
        logger.setLevel(Level.DEBUG);
        try {
            cache.evict("prefix*");
        } finally {
            logger.setLevel(previous);
        }
        verify(proxy).delete("prefix*");

        cache.clear();
        verify(proxy, never()).getKeys("*");
    }

    @Test
    @DisplayName("get(key, Callable)：命中不回源，未命中回源并回写")
    void getWithLoader() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);

        when(proxy.getObject("cached")).thenReturn("from-redis");
        AtomicInteger loads = new AtomicInteger();
        assertThat(cache.get("cached", () -> "loaded-" + loads.incrementAndGet())).isEqualTo("from-redis");
        assertThat(loads).hasValue(0);

        assertThat(cache.get("absent", () -> "loaded-" + loads.incrementAndGet())).isEqualTo("loaded-1");
        // 加载结果必须回写，否则每次调用都会重新加载
        verify(proxy).setObject("absent", "loaded-1");
    }

    @Test
    @DisplayName("get(key, Callable)：加载返回 null 时不写入，避免把空值刷进 Redis")
    void getWithNullLoader() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);

        String loaded = cache.get("absent", () -> null);
        assertThat(loaded).isNull();
        verify(proxy, never()).setObject("absent", null);
    }

    @Test
    @DisplayName("get(key, Callable)：加载异常包成 ValueRetrievalException 并带上原始 key")
    void getWithFailingLoader() {
        ExtRedisCache cache = new ExtRedisCache(CACHE_NAME, proxy);
        IllegalStateException cause = new IllegalStateException("db down");

        assertThatThrownBy(() -> cache.get("bad", () -> {
            throw cause;
        }))
                .isInstanceOf(ValueRetrievalException.class)
                .hasCause(cause)
                .hasMessageContaining("bad");
    }
}
