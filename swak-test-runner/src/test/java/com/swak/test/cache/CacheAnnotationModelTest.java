package com.swak.test.cache;

import com.swak.cache.annotation.CaffeineExpireStrategy;
import com.swak.cache.annotation.CaffeineKeyQuoteType;
import com.swak.cache.annotation.CaffeineOperation;
import com.swak.cache.annotation.CaffeineValueQuoteType;
import com.swak.cache.annotation.ExtCacheOperation;
import com.swak.cache.annotation.RedisOperation;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.time.temporal.ChronoUnit;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 注解容器模型：{@link ExtCacheOperation}、{@link CaffeineOperation}、{@link RedisOperation}。
 * <p>
 * 这三个类只做字段搬运，但它们是「注解 → 运行时配置」的唯一通道：任何一个 getter/setter 写错
 * （例如 Builder 漏赋值、setter 赋错字段），注解配的值都会静默丢失，表现为缓存行为与配置不符。
 * 所以这里对每个字段都做一次「写进去 → 读出来」的双向校验。
 */
@DisplayName("extcache 注解容器模型")
class CacheAnnotationModelTest {

    private static final Method METHOD = method();

    private static Method method() {
        try {
            return Object.class.getMethod("toString");
        } catch (NoSuchMethodException e) {
            throw new IllegalStateException(e);
        }
    }

    // ------------------------------------------------------------------ ExtCacheOperation

    @Test
    @DisplayName("无参构造 + setter 全字段往返")
    void extCacheOperationSetters() {
        ExtCacheOperation op = new ExtCacheOperation();
        assertThat(op.getName()).isNull();

        CaffeineOperation caffeine = new CaffeineOperation.Builder().maximumSize(1).build();
        RedisOperation redis = new RedisOperation.Builder().expireTime(1).build();

        op.setName("op");
        op.setClazz(CacheAnnotationModelTest.class);
        op.setMethod(METHOD);
        op.setExpireTime(60);
        op.setTimeUnit(TimeUnit.SECONDS);
        op.setMultiLevel(true);
        op.setCaffeine(caffeine);
        op.setRedis(redis);
        op.setCacheNames(new String[]{"a", "b"});
        op.setKey("#id");
        op.setValue(new String[]{"v1"});
        op.setKeyGenerator("generator");
        op.setCacheManager("manager");
        op.setCacheResolver("resolver");
        op.setCondition("#id != null");
        op.setUnless("#result == null");
        op.setSync(true);

        assertThat(op.getName()).isEqualTo("op");
        assertThat(op.getClazz()).isEqualTo(CacheAnnotationModelTest.class);
        assertThat(op.getMethod()).isSameAs(METHOD);
        assertThat(op.getExpireTime()).isEqualTo(60);
        assertThat(op.getTimeUnit()).isEqualTo(TimeUnit.SECONDS);
        assertThat(op.isMultiLevel()).isTrue();
        assertThat(op.getCaffeine()).isSameAs(caffeine);
        assertThat(op.getRedis()).isSameAs(redis);
        assertThat(op.getCacheNames()).containsExactly("a", "b");
        assertThat(op.getKey()).isEqualTo("#id");
        assertThat(op.getValue()).containsExactly("v1");
        assertThat(op.getKeyGenerator()).isEqualTo("generator");
        assertThat(op.getCacheManager()).isEqualTo("manager");
        assertThat(op.getCacheResolver()).isEqualTo("resolver");
        assertThat(op.getCondition()).isEqualTo("#id != null");
        assertThat(op.getUnless()).isEqualTo("#result == null");
        assertThat(op.isSync()).isTrue();
    }

    @Test
    @DisplayName("Builder 每个字段都能落到最终对象上")
    void extCacheOperationBuilder() {
        CaffeineOperation caffeine = new CaffeineOperation.Builder().maximumSize(2).build();
        RedisOperation redis = new RedisOperation.Builder().expireTime(2).build();

        ExtCacheOperation op = new ExtCacheOperation.Builder()
                .name("built")
                .clazz(CacheAnnotationModelTest.class)
                .method(METHOD)
                .expireTime(120)
                .timeUnit(TimeUnit.MINUTES)
                .multiLevel(true)
                .caffeine(caffeine)
                .redis(redis)
                .cacheNames(new String[]{"c1"})
                .key("#p0")
                .value(new String[]{"val"})
                .keyGenerator("gen")
                .cacheManager("cm")
                .cacheResolver("cr")
                .condition("#p0 != null")
                .unless("#result != null")
                .sync(true)
                .build();

        assertThat(op.getName()).isEqualTo("built");
        assertThat(op.getClazz()).isEqualTo(CacheAnnotationModelTest.class);
        assertThat(op.getMethod()).isSameAs(METHOD);
        assertThat(op.getExpireTime()).isEqualTo(120);
        assertThat(op.getTimeUnit()).isEqualTo(TimeUnit.MINUTES);
        assertThat(op.isMultiLevel()).isTrue();
        assertThat(op.getCaffeine()).isSameAs(caffeine);
        assertThat(op.getRedis()).isSameAs(redis);
        assertThat(op.getCacheNames()).containsExactly("c1");
        assertThat(op.getKey()).isEqualTo("#p0");
        assertThat(op.getValue()).containsExactly("val");
        assertThat(op.getKeyGenerator()).isEqualTo("gen");
        assertThat(op.getCacheManager()).isEqualTo("cm");
        assertThat(op.getCacheResolver()).isEqualTo("cr");
        assertThat(op.getCondition()).isEqualTo("#p0 != null");
        assertThat(op.getUnless()).isEqualTo("#result != null");
        assertThat(op.isSync()).isTrue();
    }

    // ------------------------------------------------------------------ RedisOperation

    @Test
    @DisplayName("RedisOperation setter 与 Builder 双向一致")
    void redisOperation() {
        // 没有公开无参构造，setter 只能作用在 Builder 产出的实例上
        RedisOperation bySetter = new RedisOperation.Builder().build();
        assertThat(bySetter.getUseRedisTemplate()).isNull();
        assertThat(bySetter.getExpireTime()).isZero();
        assertThat(bySetter.getTimeUnit()).isNull();
        bySetter.setUseRedisTemplate("redisTemplate");
        bySetter.setExpireTime(90);
        bySetter.setTimeUnit(TimeUnit.HOURS);
        assertThat(bySetter.getUseRedisTemplate()).isEqualTo("redisTemplate");
        assertThat(bySetter.getExpireTime()).isEqualTo(90);
        assertThat(bySetter.getTimeUnit()).isEqualTo(TimeUnit.HOURS);

        RedisOperation byBuilder = new RedisOperation.Builder()
                .useRedisTemplate("otherTemplate")
                .expireTime(300)
                .timeUnit(TimeUnit.DAYS)
                .build();
        assertThat(byBuilder.getUseRedisTemplate()).isEqualTo("otherTemplate");
        assertThat(byBuilder.getExpireTime()).isEqualTo(300);
        assertThat(byBuilder.getTimeUnit()).isEqualTo(TimeUnit.DAYS);
    }

    // ------------------------------------------------------------------ CaffeineOperation

    @Test
    @DisplayName("CaffeineOperation setter 全字段往返")
    void caffeineOperationSetters() {
        // 同样只提供 Builder 构造
        CaffeineOperation op = new CaffeineOperation.Builder().build();
        op.setMaximumSize(1000);
        op.setMaximumWeight(2048);
        op.setWeigher4MaximumWeight("weigher");
        op.setInitialCapacity(32);
        op.setRefreshAfterWrite(10);
        op.setTimeUnit4Refresh(ChronoUnit.MINUTES);
        op.setCacheLoader4Refresh("loader");
        op.setRecordStats(true);
        op.setKeyQuoteType(CaffeineKeyQuoteType.WEAK);
        op.setValueQuoteType(CaffeineValueQuoteType.SOFT);
        op.setExpireTime(30);
        op.setTimeUnit(ChronoUnit.SECONDS);
        op.setExpireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_ACCESS);

        assertThat(op.getMaximumSize()).isEqualTo(1000);
        assertThat(op.getMaximumWeight()).isEqualTo(2048);
        assertThat(op.getWeigher4MaximumWeight()).isEqualTo("weigher");
        assertThat(op.getInitialCapacity()).isEqualTo(32);
        assertThat(op.getRefreshAfterWrite()).isEqualTo(10);
        assertThat(op.getTimeUnit4Refresh()).isEqualTo(ChronoUnit.MINUTES);
        assertThat(op.getCacheLoader4Refresh()).isEqualTo("loader");
        assertThat(op.isRecordStats()).isTrue();
        assertThat(op.getKeyQuoteType()).isEqualTo(CaffeineKeyQuoteType.WEAK);
        assertThat(op.getValueQuoteType()).isEqualTo(CaffeineValueQuoteType.SOFT);
        assertThat(op.getExpireTime()).isEqualTo(30);
        assertThat(op.getTimeUnit()).isEqualTo(ChronoUnit.SECONDS);
        assertThat(op.getExpireStrategy()).isEqualTo(CaffeineExpireStrategy.EXPIRE_AFTER_ACCESS);
    }

    @Test
    @DisplayName("CaffeineOperation.Builder 全字段落地")
    void caffeineOperationBuilder() {
        CaffeineOperation op = new CaffeineOperation.Builder()
                .maximumSize(10)
                .maximumWeight(20)
                .weigher4MaximumWeight("w")
                .initialCapacity(4)
                .refreshAfterWrite(5)
                .timeUnit4Refresh(ChronoUnit.HOURS)
                .cacheLoader4Refresh("l")
                .recordStats(true)
                .keyQuoteType(CaffeineKeyQuoteType.WEAK)
                .valueQuoteType(CaffeineValueQuoteType.WEAK)
                .expireTime(15)
                .timeUnit(ChronoUnit.DAYS)
                .expireStrategy(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE)
                .build();

        assertThat(op.getMaximumSize()).isEqualTo(10);
        assertThat(op.getMaximumWeight()).isEqualTo(20);
        assertThat(op.getWeigher4MaximumWeight()).isEqualTo("w");
        assertThat(op.getInitialCapacity()).isEqualTo(4);
        assertThat(op.getRefreshAfterWrite()).isEqualTo(5);
        assertThat(op.getTimeUnit4Refresh()).isEqualTo(ChronoUnit.HOURS);
        assertThat(op.getCacheLoader4Refresh()).isEqualTo("l");
        assertThat(op.isRecordStats()).isTrue();
        assertThat(op.getKeyQuoteType()).isEqualTo(CaffeineKeyQuoteType.WEAK);
        assertThat(op.getValueQuoteType()).isEqualTo(CaffeineValueQuoteType.WEAK);
        assertThat(op.getExpireTime()).isEqualTo(15);
        assertThat(op.getTimeUnit()).isEqualTo(ChronoUnit.DAYS);
        assertThat(op.getExpireStrategy()).isEqualTo(CaffeineExpireStrategy.EXPIRE_AFTER_WRITE);
    }
}
