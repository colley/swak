package com.swak.test.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.swak.cache.ExtCacheRepository;
import com.swak.cache.annotation.CaffeineExpireStrategy;
import com.swak.cache.annotation.CaffeineKeyQuoteType;
import com.swak.cache.annotation.CaffeineOperation;
import com.swak.cache.annotation.CaffeineValueQuoteType;
import com.swak.cache.annotation.ExtCacheOperation;
import com.swak.cache.annotation.RedisOperation;
import com.swak.cache.caffeine.ExtCaffeineCacheManager;
import com.swak.cache.manager.ExtCacheManager;
import com.swak.cache.manager.MultiLevelCache;
import com.swak.cache.redis.ExtRedisCache;
import com.swak.cache.redis.ExtRedisCacheManager;
import com.swak.core.cache.DistributedCacheProxy;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import java.lang.reflect.Constructor;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 缓存管理器的边缘分支：构造方式、取不到配置时的兜底、Caffeine 参数为「注解默认值」时的取舍。
 * <p>
 * 这些分支正常业务里很少走，但一旦写错就是启动失败（Caffeine 对负参数、缺 weigher 都会直接抛），
 * 所以单独用一个类兜住，不跟主链路用例混在一起。
 */
@DisplayName("缓存管理器边缘分支")
class CacheManagerEdgeTest {

    // ------------------------------------------------------------------ ExtCaffeineCacheManager

    @Test
    @DisplayName("私有构造出的实例仍是 dynamic + 允许空值，可直接当兜底管理器")
    void caffeineManagerFromNoArgConstructor() throws Exception {
        Constructor<ExtCaffeineCacheManager> constructor = ExtCaffeineCacheManager.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        ExtCaffeineCacheManager manager = constructor.newInstance();

        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
        assertThat(manager.isAllowNullValues()).isTrue();
        // dynamic 默认 true，没仓储时按需建缓存
        assertThat(manager.getCache("lazy")).isInstanceOf(CaffeineCache.class);
    }

    @Test
    @DisplayName("无仓储且 dynamic=false 时不兜底建缓存")
    void caffeineManagerWithoutRepositoryNotDynamic() {
        ExtCaffeineCacheManager manager = new ExtCaffeineCacheManager.Builder()
                .dynamic(false)
                .allowNullValues(true)
                .cacheBuilder(Caffeine.newBuilder())
                .build();
        manager.afterPropertiesSet();

        assertThat(manager.getCache("lazy")).isNull();
    }

    @Test
    @DisplayName("仓储里值为 null 时退回 Caffeine 默认配置，不抛空指针")
    void caffeineManagerWithNullOperation() {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("null-op", null);

        ExtCaffeineCacheManager manager = manager(caffeineRepository(ops));
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).contains("null-op");
        Cache cache = manager.getCache("null-op");
        cache.put("k", "v");
        assertThat(cache.get("k").get()).isEqualTo("v");
    }

    @Test
    @DisplayName("刷新周期、弱引用/软引用、统计开关都能落到原生 Caffeine 上")
    void caffeineManagerQuoteAndRefreshOptions() {
        Map<String, CaffeineOperation> refreshing = new HashMap<>();
        refreshing.put("refresh", op(b -> {
            b.setRefreshAfterWrite(10);
            b.setTimeUnit4Refresh(ChronoUnit.SECONDS);
        }));

        // refreshAfterWrite 只对 LoadingCache 生效，必须配 CacheLoader
        ExtCaffeineCacheManager withLoader = new ExtCaffeineCacheManager.Builder()
                .cacheRepository(caffeineRepository(refreshing))
                .dynamic(true)
                .allowNullValues(true)
                .cacheBuilder(Caffeine.newBuilder())
                .cacheLoader(key -> "loaded-" + key)
                .build();
        withLoader.afterPropertiesSet();
        assertThat(withLoader.getCacheNames()).contains("refresh");
        assertThat(withLoader.getCache("refresh").get("k").get()).isEqualTo("loaded-k");

        Map<String, CaffeineOperation> quoting = new HashMap<>();
        quoting.put("weak-key", op(b -> b.setKeyQuoteType(CaffeineKeyQuoteType.WEAK)));
        quoting.put("weak-value", op(b -> b.setValueQuoteType(CaffeineValueQuoteType.WEAK)));
        quoting.put("soft-value", op(b -> b.setValueQuoteType(CaffeineValueQuoteType.SOFT)));
        // 显式 DEFAULT：既不加弱引用也不加软引用，只走日志分支
        quoting.put("default-value", op(b -> b.setValueQuoteType(CaffeineValueQuoteType.DEFAULT)));

        ExtCaffeineCacheManager manager = manager(caffeineRepository(quoting));
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).contains("weak-key", "weak-value", "soft-value", "default-value");
    }

    @Test
    @DisplayName("配了刷新周期却没给 CacheLoader 时降级为不刷新，不让启动失败")
    void caffeineManagerIgnoresRefreshWithoutLoader() {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("refresh-no-loader", op(b -> {
            b.setRefreshAfterWrite(10);
            b.setTimeUnit4Refresh(ChronoUnit.SECONDS);
        }));

        ExtCaffeineCacheManager manager = manager(caffeineRepository(ops));

        // 不抛 IllegalState，缓存照常可用
        manager.afterPropertiesSet();
        Cache cache = manager.getCache("refresh-no-loader");
        cache.put("k", "v");
        assertThat(cache.get("k").get()).isEqualTo("v");
    }

    @Test
    @DisplayName("过期策略无法识别时直接报错，而不是静默忽略过期时间")
    void caffeineManagerRejectsUnknownExpireStrategy() {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("bad", op(b -> {
            b.setExpireTime(10);
            b.setExpireStrategy(null);
        }));

        ExtCaffeineCacheManager manager = manager(caffeineRepository(ops));

        assertThatThrownBy(manager::afterPropertiesSet)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("cannot discern CaffeineExpireStrategyEnum");
    }

    // ------------------------------------------------------------------ ExtCacheManager

    @Test
    @DisplayName("默认管理器构造：无仓储时所有名字都落到默认管理器")
    void extCacheManagerDefaultConstructor() {
        CacheManager delegate = new ConcurrentMapCacheManager();
        ExtCacheManager manager = new ExtCacheManager(delegate);

        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
        Cache cache = manager.getCache("anything");
        assertThat(cache).isSameAs(delegate.getCache("anything"));
    }

    @Test
    @DisplayName("仓储能按名字给出配置时，缺失的缓存也能按注解配置创建")
    void extCacheManagerCreatesMissingCacheFromRepository() {
        ExtCacheOperation operation = new ExtCacheOperation.Builder()
                .name("lazy")
                .cacheNames(new String[]{"lazy"})
                .key("#id")
                .caffeine(new CaffeineOperation.Builder().maximumSize(10).build())
                .build();
        ExtCacheRepository repository = new ExtCacheRepository() {
            @Override
            public ExtCacheOperation determineExtCacheOop(String name) {
                return "lazy".equals(name) ? operation : null;
            }

            @Override
            public Map<String, ExtCacheOperation> loadExtCacheableOop() {
                // 启动时不预加载，逼 getCache 走 getMissingCache
                return Map.of();
            }

            @Override
            public Map<String, RedisOperation> loadExtRedisOop() {
                return Map.of();
            }

            @Override
            public Map<String, CaffeineOperation> loadCaffeineOop() {
                return Map.of();
            }
        };

        ExtCacheManager manager = new ExtCacheManager.Builder()
                .cacheRepository(repository)
                .redisCacheProxy(mock(DistributedCacheProxy.class))
                .defaultCacheManager(new ConcurrentMapCacheManager())
                .dynamic(true)
                .allowNullValues(true)
                .build();
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
        assertThat(manager.getCache("lazy")).isInstanceOf(CaffeineCache.class);
    }

    // ------------------------------------------------------------------ ExtRedisCacheManager

    @Test
    @DisplayName("私有构造出的 Redis 管理器没有任何缓存")
    void redisManagerFromNoArgConstructor() throws Exception {
        Constructor<ExtRedisCacheManager> constructor = ExtRedisCacheManager.class.getDeclaredConstructor();
        constructor.setAccessible(true);
        ExtRedisCacheManager manager = constructor.newInstance();

        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
    }

    @Test
    @DisplayName("仓储里没有 Redis 配置时不预加载任何缓存")
    void redisManagerWithEmptyConfiguration() {
        ExtRedisCacheManager manager = new ExtRedisCacheManager.Builder()
                .cacheRepository(caffeineRepository(Map.of()))
                .customCache(mock(DistributedCacheProxy.class))
                .build();
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
    }

    @Test
    @DisplayName("按 ExtCacheable 的过期时间换算成秒写入 Redis")
    void redisManagerConvertsExpireTimeToSeconds() {
        DistributedCacheProxy proxy = mock(DistributedCacheProxy.class);
        ExtCacheOperation operation = new ExtCacheOperation.Builder()
                .name("ttl")
                .cacheNames(new String[]{"ttl"})
                // 5 分钟应换算成 300 秒
                .expireTime(5)
                .timeUnit(TimeUnit.MINUTES)
                .build();
        ExtCacheRepository repository = new ExtCacheRepository() {
            @Override
            public ExtCacheOperation determineExtCacheOop(String name) {
                return "ttl".equals(name) ? operation : null;
            }

            @Override
            public Map<String, ExtCacheOperation> loadExtCacheableOop() {
                return Map.of();
            }

            @Override
            public Map<String, RedisOperation> loadExtRedisOop() {
                return Map.of();
            }

            @Override
            public Map<String, CaffeineOperation> loadCaffeineOop() {
                return Map.of();
            }
        };

        ExtRedisCacheManager manager = new ExtRedisCacheManager.Builder()
                .cacheRepository(repository)
                .customCache(proxy)
                .build();
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
        Cache cache = manager.getCache("ttl");
        assertThat(cache).isInstanceOf(ExtRedisCache.class);

        cache.put("k", "v");
        verify(proxy).setObject("k", "v", 300L, TimeUnit.SECONDS);
    }

    // ------------------------------------------------------------------ MultiLevelCache

    @Test
    @DisplayName("一级未命中时按类型与 Callable 回落二级缓存")
    void multiLevelCacheFallsBackToSecond() {
        CaffeineCache first = new CaffeineCache("first", Caffeine.newBuilder().build());
        CaffeineCache second = new CaffeineCache("second", Caffeine.newBuilder().build());
        MultiLevelCache cache = new MultiLevelCache(first, second) {
        };

        // 只往二级写，一级为空
        second.put("num", 42);
        assertThat(cache.get("num", Integer.class)).isEqualTo(42);

        // 一级通过 loader 也拿不到值（loader 返回 null），继续问二级
        second.put("text", "from-second");
        String fromSecond = cache.get("text", () -> null);
        assertThat(fromSecond).isEqualTo("from-second");

        // 两级都没有才返回 null
        String absent = cache.get("absent", () -> null);
        assertThat(absent).isNull();
    }

    // ------------------------------------------------------------------ helpers

    private static ExtCaffeineCacheManager manager(ExtCacheRepository repository) {
        return new ExtCaffeineCacheManager.Builder()
                .cacheRepository(repository)
                .dynamic(true)
                .allowNullValues(true)
                .cacheBuilder(Caffeine.newBuilder())
                .build();
    }

    private static ExtCacheRepository caffeineRepository(Map<String, CaffeineOperation> caffeineOps) {
        return new ExtCacheRepository() {
            @Override
            public ExtCacheOperation determineExtCacheOop(String name) {
                return null;
            }

            @Override
            public Map<String, ExtCacheOperation> loadExtCacheableOop() {
                return Map.of();
            }

            @Override
            public Map<String, RedisOperation> loadExtRedisOop() {
                return Map.of();
            }

            @Override
            public Map<String, CaffeineOperation> loadCaffeineOop() {
                return caffeineOps;
            }
        };
    }

    private static CaffeineOperation op(Consumer<CaffeineOperation> customizer) {
        CaffeineOperation operation = new CaffeineOperation.Builder()
                .initialCapacity(16)
                .maximumSize(-1)
                .maximumWeight(-1)
                .expireTime(-1)
                .timeUnit(ChronoUnit.SECONDS)
                .timeUnit4Refresh(ChronoUnit.SECONDS)
                .expireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE)
                .build();
        customizer.accept(operation);
        return operation;
    }
}
