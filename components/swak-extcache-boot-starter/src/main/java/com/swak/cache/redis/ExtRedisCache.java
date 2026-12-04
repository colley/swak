package com.swak.cache.redis;

import com.swak.core.cache.DistributedCacheProxy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.cache.support.AbstractValueAdaptingCache;
import org.springframework.util.Assert;

import java.util.concurrent.Callable;
import java.util.concurrent.TimeUnit;
import java.util.function.Function;

public class ExtRedisCache extends AbstractValueAdaptingCache {
	private Logger logger = LoggerFactory.getLogger(ExtRedisCache.class);

	private final String name;

	private final DistributedCacheProxy cache;

	/**
	 * TimeUnit is SECONDS
	 */
	private long entryTimeout = -1;

	public ExtRedisCache(String name, DistributedCacheProxy cache) {
		this(name, cache, -1, true);
	}

	public ExtRedisCache(String name, DistributedCacheProxy cache, long entryTimeout) {
		this(name, cache, entryTimeout, true);
	}

	public ExtRedisCache(String name, DistributedCacheProxy cache, long entryTimeout, boolean allowNullValues) {
		super(allowNullValues);
		Assert.notNull(cache, "[Swak-Cache] DistributedCacheProxy is required; it must not be null");
		Assert.notNull(name, "[Swak-Cache] name is required; it must not be null");
		this.name = name;
		this.cache = cache;
		// 之前漏了这句：构造器传进来的过期时间被直接丢弃，Redis 里的 key 永远不过期。
		this.entryTimeout = entryTimeout;
	}

	@Override
	public String getName() {
		return name;
	}

	@Override
	public DistributedCacheProxy getNativeCache() {
		return cache;
	}

	@Override
	protected Object lookup(Object key) {
		final String lastKey = String.valueOf(key);
		return cache.getObject(lastKey);
	}

	@Override
	public void evict(final Object key) {
		final String lastKey = String.valueOf(key);
		if (logger.isDebugEnabled()) {
			logger.debug("[Swak-Cache] Removing from cache, key " + (lastKey.endsWith("*") ? "pattern:" : ":") + lastKey);
		}
		cache.delete(lastKey);
	}

	@Override
	public void clear() {
	}

	public void setEntryTimeout(Integer entryTimeout) {
		this.entryTimeout = entryTimeout;
	}

	@SuppressWarnings("unchecked")
	@Override
	public <T> T get(Object key, Callable<T> valueLoader) {
		Object cached = lookup(key);
		if (cached != null) {
			return (T) fromStoreValue(cached);
		}
		// 加载出来的值必须回写：Cache#get(Object, Callable) 的语义就是「没有就加载并缓存」，
		// 只加载不写回会让 sync=true 的方法每次都穿透到真实数据源，缓存形同虚设。
		Object value = fromStoreValue(new LoadFunction(valueLoader).apply(key));
		if (value != null) {
			put(key, value);
		}
		return (T) value;
	}

	@Override
	public void put(Object key, Object value) {
		final String lastKey = String.valueOf(key);
		if (entryTimeout > 0) {
			cache.setObject(lastKey, value, entryTimeout, TimeUnit.SECONDS);
		} else {
			cache.setObject(lastKey, value);
		}
	}

	private class LoadFunction implements Function<Object, Object> {

		private final Callable<?> valueLoader;

		public LoadFunction(Callable<?> valueLoader) {
			this.valueLoader = valueLoader;
		}

		@Override
		public Object apply(Object o) {
			try {
				return toStoreValue(this.valueLoader.call());
			} catch (Exception ex) {
				throw new ValueRetrievalException(o, this.valueLoader, ex);
			}
		}
	}
}
