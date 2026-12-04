package com.swak.test.cache;

import com.swak.cache.manager.ExtCacheManager;
import com.swak.cache.spring.configuration.SwakCacheAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.cache.Cache;
import org.springframework.cache.concurrent.ConcurrentMapCache;
import org.springframework.cache.interceptor.CacheErrorHandler;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@code SwakCacheAutoConfiguration} 里的 {@code LoggingCacheErrorHandler}：
 * 缓存读写失败先打日志、再按 Spring 默认语义把异常抛给业务。
 * <p>
 * 处理器是包级私有类，只能通过 {@code errorHandler()} 拿到实例；两条分支（缓存对象为空 / 不为空）
 * 由缓存名格式化逻辑区分。
 */
@DisplayName("缓存异常处理器")
class SwakCacheErrorHandlerTest {

    private final SwakCacheAutoConfiguration configuration = new SwakCacheAutoConfiguration();

    private final CacheErrorHandler handler = configuration.errorHandler();

    private final Cache cache = new ConcurrentMapCache("orders");

    @Test
    @DisplayName("get / put / evict / clear 记录后原样抛出")
    void rethrowsWithCacheName() {
        IllegalStateException boom = new IllegalStateException("boom");

        assertThatThrownBy(() -> handler.handleCacheGetError(boom, cache, "k")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCachePutError(boom, cache, "k", "v")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCacheEvictError(boom, cache, "k")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCacheClearError(boom, cache)).isSameAs(boom);
    }

    @Test
    @DisplayName("缓存对象为空时用 unknown 占位，不影响异常抛出")
    void rethrowsWithoutCache() {
        IllegalStateException boom = new IllegalStateException("boom");

        assertThatThrownBy(() -> handler.handleCacheGetError(boom, null, "k")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCachePutError(boom, null, "k", "v")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCacheEvictError(boom, null, "k")).isSameAs(boom);
        assertThatThrownBy(() -> handler.handleCacheClearError(boom, null)).isSameAs(boom);
    }

    @Test
    @DisplayName("CachingConfigurer#cacheManager 与 Bean 方法走同一构建逻辑")
    void cacheManagerDelegate() {
        assertThat(configuration.cacheManager()).isInstanceOf(ExtCacheManager.class);
    }
}
