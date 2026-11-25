package com.swak.test.cache;

import com.github.benmanes.caffeine.cache.Caffeine;
import com.swak.cache.DefaultExtCacheRepository;
import com.swak.cache.ExtCacheRepository;
import com.swak.cache.annotation.CaffeineExpireStrategy;
import com.swak.cache.annotation.CaffeineOperation;
import com.swak.cache.annotation.ExtCacheOperation;
import com.swak.cache.annotation.ExtCacheable;
import com.swak.cache.annotation.Redis;
import com.swak.cache.annotation.RedisOperation;
import com.swak.cache.caffeine.ExtCaffeineCacheManager;
import com.swak.cache.manager.ExtCacheManager;
import com.swak.cache.manager.MultiLevelCache;
import com.swak.cache.parser.SwakExtCacheAnnotationParser;
import com.swak.cache.redis.ExtRedisCache;
import com.swak.cache.redis.ExtRedisCacheManager;
import com.swak.core.cache.DistributedCacheProxy;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.caffeine.CaffeineCache;
import org.springframework.cache.concurrent.ConcurrentMapCacheManager;

import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * extcache 缓存装配链路：注解解析 → 操作仓储 → 各级 CacheManager → 多级缓存。
 * <p>
 * 这条链路以前基本没有用例，而它的问题都出现在「启动阶段」：集合不可变、Caffeine 参数为负、
 * 多级缓存建了不返回。用内存实现即可覆盖，不需要真 Redis。
 */
@DisplayName("extcache 缓存装配")
class ExtCacheTest {

    // ------------------------------------------------------------------ 注解解析

    public static class CacheFixtureService {

        @ExtCacheable(cacheNames = "anno-plain", key = "#id")
        public String plain(Long id) {
            return "plain";
        }

        @ExtCacheable(cacheNames = "anno-full", key = "#id", multiLevel = true, expireTime = 30,
                timeUnit = TimeUnit.MINUTES,
                caffeine = @com.swak.cache.annotation.Caffeine(maximumSize = 100, expireTime = 60, recordStats = true,
                        expireStrategy = CaffeineExpireStrategy.EXPIRE_AFTER_ACCESS),
                redis = @Redis(expireTime = 45))
        public String full(Long id) {
            return "full";
        }

        @ExtCacheable(cacheNames = "anno-bad-key", key = "#id", keyGenerator = "myGenerator")
        public String badKey(Long id) {
            return "bad";
        }

        @ExtCacheable(cacheNames = "anno-bad-manager", key = "#id", cacheManager = "cacheManager",
                cacheResolver = "cacheResolver")
        public String badManager(Long id) {
            return "bad";
        }
    }

    private final SwakExtCacheAnnotationParser parser = new SwakExtCacheAnnotationParser();

    /**
     * 注解注册进的是静态仓储，不清掉会污染同一 JVM 里后跑的自动装配用例
     * （它们会用 DefaultExtCacheRepository 看到本用例注册的缓存名）。
     */
    @AfterEach
    void clearStaticRepository() {
        DefaultExtCacheRepository repository = new DefaultExtCacheRepository();
        repository.loadExtCacheableOop().clear();
        repository.loadCaffeineOop().clear();
        repository.loadExtRedisOop().clear();
    }

    @Test
    @DisplayName("未配置 caffeine/redis 时只带基础属性")
    void parsePlainAnnotation() throws Exception {
        ExtCacheOperation op = single(parser.parseAnnotations(
                CacheFixtureService.class.getMethod("plain", Long.class), CacheFixtureService.class));

        assertThat(op.getCacheNames()).containsExactly("anno-plain");
        assertThat(op.getKey()).isEqualTo("#id");
        assertThat(op.getCaffeine()).isNull();
        assertThat(op.getRedis()).isNull();
        assertThat(op.isMultiLevel()).isFalse();
        // 注解默认 expireTime = -1，表示永不过期
        assertThat(op.getExpireTime()).isEqualTo(-1);
    }

    @Test
    @DisplayName("caffeine/redis 子注解与过期时间都会被解析进操作对象")
    void parseFullAnnotation() throws Exception {
        ExtCacheOperation op = single(parser.parseAnnotations(
                CacheFixtureService.class.getMethod("full", Long.class), CacheFixtureService.class));

        assertThat(op.isMultiLevel()).isTrue();
        assertThat(op.getExpireTime()).isEqualTo(30);
        assertThat(op.getTimeUnit()).isEqualTo(TimeUnit.MINUTES);

        CaffeineOperation caffeine = op.getCaffeine();
        assertThat(caffeine.getMaximumSize()).isEqualTo(100);
        assertThat(caffeine.getExpireTime()).isEqualTo(60);
        assertThat(caffeine.getTimeUnit()).isEqualTo(ChronoUnit.SECONDS);
        assertThat(caffeine.getExpireStrategy()).isEqualTo(CaffeineExpireStrategy.EXPIRE_AFTER_ACCESS);
        assertThat(caffeine.isRecordStats()).isTrue();

        RedisOperation redis = op.getRedis();
        assertThat(redis.getExpireTime()).isEqualTo(45);
        assertThat(redis.getTimeUnit()).isEqualTo(TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("类级别不解析，直接返回空集合")
    void parseClassReturnsEmpty() {
        assertThat(parser.parseAnnotations(CacheFixtureService.class)).isEmpty();
        assertThat(parser.parseAnnotations(Object.class)).isEmpty();
    }

    @Test
    @DisplayName("key 与 keyGenerator、cacheManager 与 cacheResolver 互斥")
    void mutuallyExclusiveAttributes() throws Exception {
        assertThatThrownBy(() -> parser.parseAnnotations(
                CacheFixtureService.class.getMethod("badKey", Long.class), CacheFixtureService.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mutually exclusive");

        assertThatThrownBy(() -> parser.parseAnnotations(
                CacheFixtureService.class.getMethod("badManager", Long.class), CacheFixtureService.class))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("mutually exclusive");
    }

    /**
     * 注册用例的夹具：只放合法注解，避免非法组合在遍历所有方法时提前抛错。
     */
    public static class ValidCacheService {

        @ExtCacheable(cacheNames = "anno-plain", key = "#id")
        public String plain(Long id) {
            return "plain";
        }

        @ExtCacheable(cacheNames = "anno-full", key = "#id", expireTime = 30,
                caffeine = @com.swak.cache.annotation.Caffeine(maximumSize = 100),
                redis = @Redis(expireTime = 45))
        public String full(Long id) {
            return "full";
        }
    }

    @Test
    @DisplayName("后置处理把注解注册进仓储，供 CacheManager 按名字取配置")
    void registerIntoRepository() {
        parser.postBeanAfterInitialization(new ValidCacheService(), "validCacheService");

        DefaultExtCacheRepository repository = new DefaultExtCacheRepository();
        ExtCacheOperation plain = repository.determineExtCacheOop("anno-plain");
        assertThat(plain).isNotNull();
        assertThat(plain.getKey()).isEqualTo("#id");

        assertThat(repository.loadExtCacheableOop()).containsKey("anno-full");
        assertThat(repository.loadCaffeineOop()).containsKey("anno-full");
        assertThat(repository.loadExtRedisOop()).containsKey("anno-full");

        // 未注册的名字返回 null，不抛异常
        assertThat(repository.determineExtCacheOop("not-exists")).isNull();
    }

    // ------------------------------------------------------------------ Caffeine 管理器

    @Test
    @DisplayName("按仓储里的配置创建 Caffeine 缓存，默认参数不报错")
    void caffeineManagerLoadsConfiguredCaches() {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("c-max", caffeineOp(b -> b.setMaximumSize(10)));
        ops.put("c-weight", caffeineOp(b -> b.setMaximumWeight(1024)));
        ops.put("c-write", caffeineOp(b -> {
            b.setExpireTime(60);
            b.setExpireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE);
        }));
        ops.put("c-access", caffeineOp(b -> {
            b.setExpireTime(60);
            b.setExpireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_ACCESS);
        }));
        ops.put("c-stats", caffeineOp(b -> b.setRecordStats(true)));
        // 注解默认值：maximumSize=-1、maximumWeight=-1、expireTime=-1
        ops.put("c-default", caffeineOp(b -> {
        }));

        ExtCaffeineCacheManager manager = caffeineManager(caffeineRepository(ops), true);
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).contains("c-max", "c-weight", "c-write", "c-access", "c-stats",
                "c-default");

        Cache cache = manager.getCache("c-max");
        assertThat(cache).isInstanceOf(CaffeineCache.class);
        cache.put("k", "v");
        assertThat(cache.get("k").get()).isEqualTo("v");
        cache.evict("k");
        assertThat(cache.get("k")).isNull();
    }

    @Test
    @DisplayName("配置了过期时间就真的会过期")
    void caffeineManagerHonoursExpireTime() throws Exception {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("c-ttl", caffeineOp(b -> {
            b.setExpireTime(1);
            b.setTimeUnit(ChronoUnit.MILLIS);
            b.setExpireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE);
        }));

        ExtCaffeineCacheManager manager = caffeineManager(caffeineRepository(ops), true);
        manager.afterPropertiesSet();

        Cache cache = manager.getCache("c-ttl");
        cache.put("k", "v");
        assertThat(cache.get("k")).isNotNull();
        Thread.sleep(30);
        ((CaffeineCache) cache).getNativeCache().cleanUp();
        assertThat(cache.get("k")).isNull();
    }

    @Test
    @DisplayName("仓储为空时按 dynamic 决定是否兜底创建")
    void caffeineManagerDynamicSwitch() {
        ExtCaffeineCacheManager dynamic = caffeineManager(caffeineRepository(Map.of()), true);
        dynamic.afterPropertiesSet();
        assertThat(dynamic.getCache("not-configured")).isNotNull();

        ExtCaffeineCacheManager fixed = caffeineManager(caffeineRepository(Map.of()), false);
        fixed.afterPropertiesSet();
        assertThat(fixed.getCache("not-configured")).isNull();

        ExtCaffeineCacheManager noRepository = new ExtCaffeineCacheManager.Builder()
                .dynamic(true).allowNullValues(true).cacheBuilder(Caffeine.newBuilder()).build();
        noRepository.afterPropertiesSet();
        assertThat(noRepository.getCacheNames()).isEmpty();
        assertThat(noRepository.getCache("lazy")).isNotNull();
    }

    @Test
    @DisplayName("统一 builder 与 CacheLoader 生效")
    void caffeineManagerBuilderAndLoader() {
        ExtCaffeineCacheManager manager = new ExtCaffeineCacheManager.Builder()
                .dynamic(true)
                .allowNullValues(false)
                .cacheRepository(caffeineRepository(Map.of()))
                .cacheBuilder(Caffeine.newBuilder().maximumSize(5))
                .cacheLoader(key -> "loaded-" + key)
                .build();
        manager.afterPropertiesSet();
        assertThat(manager.isAllowNullValues()).isFalse();

        Cache cache = manager.getCache("with-loader");
        assertThat(cache.get("k").get()).isEqualTo("loaded-k");
        manager.setAllowNullValues(true);
        assertThat(manager.isAllowNullValues()).isTrue();
    }

    @Test
    @DisplayName("CacheLoader 反射重新构建空仓储时也能拿到缓存")
    void caffeineManagerMissingCacheUsesRepositoryConfig() {
        Map<String, CaffeineOperation> ops = new HashMap<>();
        ops.put("c-missing", caffeineOp(b -> b.setMaximumSize(3)));
        ExtCaffeineCacheManager manager = caffeineManager(caffeineRepository(ops), true);
        manager.afterPropertiesSet();

        assertThat(manager.getCache("c-missing")).isInstanceOf(CaffeineCache.class);
        assertThat(manager.getCache("other")).isInstanceOf(CaffeineCache.class);
    }

    // ------------------------------------------------------------------ Redis 管理器

    @Test
    @DisplayName("Redis 管理器按仓储配置装载，缺失配置时按默认 TTL 建缓存")
    void redisManagerLoadsCaches() {
        DistributedCacheProxy proxy = mock(DistributedCacheProxy.class);
        Map<String, RedisOperation> redisOps = new HashMap<>();
        RedisOperation op = new RedisOperation.Builder().expireTime(30).timeUnit(TimeUnit.SECONDS).build();
        redisOps.put("r-ttl", op);

        ExtCacheRepository repository = repository(Map.of(), redisOps, Map.of(
                "r-ttl", operation("r-ttl", null, op, false),
                "r-plain", operation("r-plain", null, null, false)));

        ExtRedisCacheManager manager = new ExtRedisCacheManager.Builder()
                .cacheRepository(repository).customCache(proxy).build();
        manager.afterPropertiesSet();
        assertThat(manager.getCacheNames()).contains("r-ttl");

        assertThat(manager.getCache("r-ttl")).isInstanceOf(ExtRedisCache.class);
        // 仓储里没有该名字 → 走默认构造
        assertThat(manager.getCache("r-unknown")).isInstanceOf(ExtRedisCache.class);

        ExtRedisCacheManager empty = new ExtRedisCacheManager.Builder()
                .customCache(proxy).build();
        empty.afterPropertiesSet();
        assertThat(empty.getCacheNames()).isEmpty();
        // 没有仓储时按默认 TTL 兜底，不能 NPE
        assertThat(empty.getCache("no-repository")).isInstanceOf(ExtRedisCache.class);
    }

    // ------------------------------------------------------------------ 多级缓存

    @Test
    @DisplayName("多级缓存：写入双写，一级未命中回填")
    void multiLevelCacheReadThrough() {
        CaffeineCache first = new CaffeineCache("first", Caffeine.newBuilder().build());
        CaffeineCache second = new CaffeineCache("second", Caffeine.newBuilder().build());
        MultiLevelCache cache = multiLevel(first, second);

        cache.put("k", "v");
        assertThat(first.get("k").get()).isEqualTo("v");
        assertThat(second.get("k").get()).isEqualTo("v");

        // 只留二级缓存的数据，读取时应回填一级
        first.evict("k");
        assertThat(cache.get("k").get()).isEqualTo("v");
        assertThat(first.get("k")).isNotNull();
    }

    @Test
    @DisplayName("多级缓存：名字与原生缓存取一级，缺失时回落二级")
    void multiLevelCacheMetadata() {
        CaffeineCache first = new CaffeineCache("first", Caffeine.newBuilder().build());
        CaffeineCache second = new CaffeineCache("second", Caffeine.newBuilder().build());

        MultiLevelCache cache = multiLevel(first, second);
        assertThat(cache.getName()).isEqualTo("first");
        assertThat(cache.getNativeCache()).isSameAs(first.getNativeCache());

        MultiLevelCache withoutFirst = multiLevel(new CaffeineCache("", Caffeine.newBuilder().build()), second);
        assertThat(withoutFirst.getName()).isEqualTo("second");
    }

    @Test
    @DisplayName("多级缓存：evict/clear/putIfAbsent/evictIfPresent/invalidate 作用于两级")
    void multiLevelCacheMutations() {
        CaffeineCache first = new CaffeineCache("first", Caffeine.newBuilder().build());
        CaffeineCache second = new CaffeineCache("second", Caffeine.newBuilder().build());
        MultiLevelCache cache = multiLevel(first, second);

        assertThat(cache.putIfAbsent("k", "v")).isNull();
        assertThat(second.get("k").get()).isEqualTo("v");

        assertThat(cache.evictIfPresent("k")).isTrue();
        assertThat(first.get("k")).isNull();
        assertThat(second.get("k")).isNull();

        cache.put("a", "1");
        cache.evict("a");
        assertThat(cache.get("a")).isNull();

        cache.put("b", "2");
        assertThat(cache.invalidate()).isTrue();
        cache.put("c", "3");
        cache.clear();
        assertThat(first.get("c")).isNull();
        assertThat(second.get("c")).isNull();
    }

    @Test
    @DisplayName("多级缓存：按类型取与 Callable 加载")
    void multiLevelCacheTypedGet() {
        CaffeineCache first = new CaffeineCache("first", Caffeine.newBuilder().build());
        CaffeineCache second = new CaffeineCache("second", Caffeine.newBuilder().build());
        MultiLevelCache cache = multiLevel(first, second);

        cache.put("num", 42);
        assertThat(cache.get("num", Integer.class)).isEqualTo(42);

        AtomicInteger loads = new AtomicInteger();
        String loaded = cache.get("lazy", () -> "loaded-" + loads.incrementAndGet());
        assertThat(loaded).isEqualTo("loaded-1");
        assertThat(cache.get("lazy", () -> "again")).isEqualTo("loaded-1");
    }

    // ------------------------------------------------------------------ 总入口 ExtCacheManager

    @Test
    @DisplayName("同时配置 caffeine 与 redis 时默认返回多级缓存")
    void extCacheManagerPrefersMultiLevelWhenBothConfigured() {
        ExtCacheManager manager = extCacheManager(fullRepository());
        manager.afterPropertiesSet();

        assertThat(manager.getCache("m-both")).isInstanceOf(MultiLevelCache.class);
        assertThat(manager.getCache("m-multi")).isInstanceOf(MultiLevelCache.class);
    }

    @Test
    @DisplayName("只配置一种缓存时按配置选实现，都没配置走默认管理器")
    void extCacheManagerFallbackChain() {
        ExtCacheManager manager = extCacheManager(fullRepository());
        manager.afterPropertiesSet();

        assertThat(manager.getCache("m-caffeine")).isInstanceOf(CaffeineCache.class);
        assertThat(manager.getCache("m-redis")).isInstanceOf(ExtRedisCache.class);
        assertThat(manager.getCache("m-none")).isNotNull();
        // 未注册的名字交给默认 CacheManager
        assertThat(manager.getCache("m-unknown")).isNotNull();
        assertThat(manager.getCacheNames()).contains("m-both", "m-caffeine", "m-redis", "m-none");
    }

    @Test
    @DisplayName("multiLevel=true 但没配 caffeine 时，一级回落默认管理器")
    void extCacheManagerMultiLevelWithoutCaffeine() {
        Map<String, ExtCacheOperation> extOps = new HashMap<>();
        extOps.put("m-multi-default", operation("m-multi-default", null,
                new RedisOperation.Builder().expireTime(10).build(), true));

        ExtCacheManager manager = extCacheManager(extCacheRepository(extOps));
        manager.afterPropertiesSet();

        Cache cache = manager.getCache("m-multi-default");
        assertThat(cache).isInstanceOf(MultiLevelCache.class);
        assertThat(cache.getName()).isEqualTo("m-multi-default");
    }

    @Test
    @DisplayName("仓储为空时所有名字都落到默认管理器")
    void extCacheManagerWithoutRepository() {
        ExtCacheManager manager = new ExtCacheManager.Builder()
                .defaultCacheManager(new ConcurrentMapCacheManager())
                .redisCacheProxy(mock(DistributedCacheProxy.class))
                .dynamic(true)
                .allowNullValues(true)
                .build();
        manager.afterPropertiesSet();

        assertThat(manager.getCacheNames()).isEmpty();
        assertThat(manager.getCache("anything")).isNotNull();
        manager.setDynamic(false);
        manager.setAllowNullValues(false);
    }

    // ------------------------------------------------------------------ helpers

    private static ExtCacheOperation single(Collection<ExtCacheOperation> ops) {
        assertThat(ops).hasSize(1);
        return ops.iterator().next();
    }

    private static MultiLevelCache multiLevel(Cache first, Cache second) {
        return new MultiLevelCache(first, second) {
        };
    }

    private static ExtCaffeineCacheManager caffeineManager(ExtCacheRepository repository, boolean dynamic) {
        return new ExtCaffeineCacheManager.Builder()
                .cacheRepository(repository)
                .dynamic(dynamic)
                .allowNullValues(true)
                .cacheBuilder(Caffeine.newBuilder())
                .build();
    }

    private static ExtCacheManager extCacheManager(ExtCacheRepository repository) {
        return new ExtCacheManager.Builder()
                .cacheRepository(repository)
                .redisCacheProxy(mock(DistributedCacheProxy.class))
                .defaultCacheManager(new ConcurrentMapCacheManager())
                .dynamic(true)
                .allowNullValues(true)
                .build();
    }

    private static CaffeineOperation caffeineOp(java.util.function.Consumer<CaffeineOperation> customizer) {
        CaffeineOperation op = new CaffeineOperation.Builder()
                .initialCapacity(16)
                .maximumSize(-1)
                .maximumWeight(-1)
                .expireTime(-1)
                .timeUnit(ChronoUnit.SECONDS)
                .timeUnit4Refresh(ChronoUnit.SECONDS)
                .expireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE)
                .build();
        customizer.accept(op);
        return op;
    }

    private static ExtCacheOperation operation(String name, CaffeineOperation caffeine, RedisOperation redis,
                                               boolean multiLevel) {
        return new ExtCacheOperation.Builder()
                .name(name)
                .cacheNames(new String[]{name})
                .key("#id")
                .caffeine(caffeine)
                .redis(redis)
                .multiLevel(multiLevel)
                .build();
    }

    /**
     * 只带 caffeine 配置的仓储。
     */
    private static ExtCacheRepository caffeineRepository(Map<String, CaffeineOperation> caffeineOps) {
        return repository(caffeineOps, Map.of(), Map.of());
    }

    /**
     * 只带 ExtCacheable 配置的仓储。
     */
    private static ExtCacheRepository extCacheRepository(Map<String, ExtCacheOperation> extOps) {
        return repository(Map.of(), Map.of(), extOps);
    }

    private static ExtCacheRepository repository(Map<String, CaffeineOperation> caffeineOps,
                                                 Map<String, RedisOperation> redisOps,
                                                 Map<String, ExtCacheOperation> extOps) {
        return new ExtCacheRepository() {
            @Override
            public ExtCacheOperation determineExtCacheOop(String name) {
                return extOps.get(name);
            }

            @Override
            public Map<String, ExtCacheOperation> loadExtCacheableOop() {
                return extOps;
            }

            @Override
            public Map<String, RedisOperation> loadExtRedisOop() {
                return redisOps;
            }

            @Override
            public Map<String, CaffeineOperation> loadCaffeineOop() {
                return caffeineOps;
            }
        };
    }

    private static ExtCacheRepository fullRepository() {
        CaffeineOperation caffeine = caffeineOp(b -> b.setMaximumSize(50));
        RedisOperation redis = new RedisOperation.Builder().expireTime(20).build();

        Map<String, ExtCacheOperation> extOps = new HashMap<>();
        extOps.put("m-both", operation("m-both", caffeine, redis, false));
        extOps.put("m-multi", operation("m-multi", caffeine, redis, true));
        extOps.put("m-caffeine", operation("m-caffeine", caffeine, null, false));
        extOps.put("m-redis", operation("m-redis", null, redis, false));
        extOps.put("m-none", operation("m-none", null, null, false));

        return extCacheRepository(extOps);
    }
}
