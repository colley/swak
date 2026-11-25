package com.swak.test.cache;

import com.swak.cache.redis.SimpleRedisCacheProxy;
import com.swak.common.exception.ArgumentException;
import com.swak.core.script.SwakScript;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.RedisSerializer;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SimpleRedisCacheProxy} 真库用例。
 * <p>
 * 代理层几乎全是对 Redis 命令的薄封装，mock {@code RedisTemplate} 只能验证「调了哪个方法」，
 * 验证不了序列化、TTL 单位、Hash/ZSet 命令是否真的落库，所以这里连真实 Redis。
 * 本地没有 Redis 时整类 skip。
 */
@DisplayName("Redis 缓存代理真库执行")
class SimpleRedisCacheProxyTest {

    private static final String HOST = System.getProperty("swak.test.redis.host", "127.0.0.1");
    private static final int PORT = Integer.parseInt(System.getProperty("swak.test.redis.port", "6379"));
    private static final String PREFIX = "swak:test:redis:";

    private static LettuceConnectionFactory connectionFactory;
    private static RedisTemplate<String, Object> redisTemplate;
    private static SimpleRedisCacheProxy proxy;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 Redis 不可用，跳过 SimpleRedisCacheProxy 真库用例");
        connectionFactory = new LettuceConnectionFactory(HOST, PORT);
        connectionFactory.afterPropertiesSet();

        redisTemplate = new RedisTemplate<>();
        redisTemplate.setConnectionFactory(connectionFactory);
        redisTemplate.setKeySerializer(RedisSerializer.string());
        redisTemplate.setHashKeySerializer(RedisSerializer.string());
        redisTemplate.afterPropertiesSet();

        proxy = new SimpleRedisCacheProxy(redisTemplate);
        proxy.afterPropertiesSet();
    }

    @AfterAll
    static void tearDown() {
        if (connectionFactory != null) {
            connectionFactory.destroy();
        }
    }

    @BeforeEach
    void cleanKeys() {
        Set<String> keys = redisTemplate.keys(PREFIX + "*");
        if (keys != null && !keys.isEmpty()) {
            redisTemplate.delete(keys);
        }
    }

    @Test
    @DisplayName("String 读写与 TTL，缺失键返回 null")
    void stringOperations() {
        proxy.setObject(PREFIX + "str", "hello");
        assertThat((String) proxy.getObject(PREFIX + "str")).isEqualTo("hello");

        proxy.setObject(PREFIX + "ttl", "v", 30, TimeUnit.SECONDS);
        assertThat(proxy.ttl(PREFIX + "ttl")).isBetween(1L, 30L);
        assertThat(proxy.expire(PREFIX + "ttl", 60, TimeUnit.SECONDS)).isTrue();

        assertThat(proxy.exists(PREFIX + "missing")).isFalse();
        assertThat((Object) proxy.getObject(PREFIX + "missing")).isNull();
    }

    @Test
    @DisplayName("set 的 exist 开关分别走覆盖与 setnx")
    void setWithExistFlag() {
        assertThat(proxy.set(PREFIX + "lock", "owner1", 30, TimeUnit.SECONDS, false)).isTrue();
        // 已存在，setnx 失败
        assertThat(proxy.set(PREFIX + "lock", "owner2", 30, TimeUnit.SECONDS, false)).isFalse();
        assertThat((String) proxy.getObject(PREFIX + "lock")).isEqualTo("owner1");

        assertThat(proxy.set(PREFIX + "lock", "owner3", 30, TimeUnit.SECONDS, true)).isTrue();
        assertThat((String) proxy.getObject(PREFIX + "lock")).isEqualTo("owner3");
    }

    @Test
    @DisplayName("计数命令 incr/incrBy/decrBy")
    void counters() {
        String key = PREFIX + "counter";
        assertThat(proxy.incr(key)).isEqualTo(1L);
        assertThat(proxy.incrBy(key, 5L)).isEqualTo(6L);
        assertThat(proxy.decrBy(key, 2L)).isEqualTo(4L);
    }

    @Test
    @DisplayName("Hash 命令：写入、读取、删字段、原子自增、批量覆盖")
    void hashOperations() {
        String key = PREFIX + "hash";
        proxy.hSet(key, "f1", "v1");
        proxy.hSet(key, "f2", "v2");

        assertThat(proxy.hExists(key, "f1")).isTrue();
        assertThat(proxy.hExists(key, "nope")).isFalse();
        assertThat((String) proxy.hGetObject(key, "f1")).isEqualTo("v1");

        Map<String, Object> all = proxy.hGetAllObject(key);
        assertThat(all).containsEntry("f1", "v1").containsEntry("f2", "v2");

        assertThat(proxy.hDel(key, "f1")).isEqualTo(1L);
        assertThat(proxy.hDel(key, Collections.singleton("f2"))).isEqualTo(1L);
        assertThat(proxy.hGetAllObject(key)).isEmpty();

        // hIncrBy 落的是 Redis 原生整数，与 Hash 的 JDK 序列化不兼容，
        // 所以单独用一个 key，避免污染其它字段的读取。
        assertThat(proxy.hIncrBy(PREFIX + "hashCounter", "count", 3L)).isEqualTo(3L);
        assertThat(proxy.hIncrBy(PREFIX + "hashCounter", "count", 2L)).isEqualTo(5L);
    }

    @Test
    @DisplayName("hSet 带过期时间会顺带设置键的 TTL")
    void hashSetWithExpire() {
        String key = PREFIX + "hashTtl";
        assertThat(proxy.hSet(key, "f", "v", 40, TimeUnit.SECONDS)).isTrue();
        assertThat((String) proxy.hGetObject(key, "f")).isEqualTo("v");
        assertThat(proxy.ttl(key)).isBetween(1L, 40L);
    }

    @Test
    @DisplayName("hGetAll 在缓存缺失时回调加载并回写")
    void hashGetAllWithLoader() {
        String key = PREFIX + "loader";
        Map<String, String> loaded = proxy.hGetAll(key, k -> {
            Map<String, String> map = new LinkedHashMap<>();
            map.put("a", "1");
            map.put("b", "2");
            return map;
        });
        assertThat(loaded).containsEntry("a", "1").containsEntry("b", "2");
        // 回写后再取，应该直接命中缓存，不再走回调
        Map<String, String> cached = proxy.hGetAll(key, k -> {
            throw new IllegalStateException("不应该再触发加载");
        });
        assertThat(cached).containsEntry("a", "1");

        // 无回调时直接返回缓存内容
        assertThat(proxy.hGetAll(key, null)).containsEntry("b", "2");
    }

    @Test
    @DisplayName("Set 命令：添加、判存在、基数、成员列表")
    void setOperations() {
        String key = PREFIX + "set";
        proxy.sAdd(key, "m1");
        proxy.sAdd(key, "m2");

        assertThat(proxy.sIsMember(key, "m1")).isTrue();
        assertThat(proxy.sIsMember(key, "m3")).isFalse();
        assertThat(proxy.sCard(key)).isEqualTo(2L);
        assertThat(proxy.sMembers(key)).containsExactlyInAnyOrder("m1", "m2");
        assertThat(proxy.sMembers(PREFIX + "emptySet")).isEmpty();
    }

    @Test
    @DisplayName("ZSet 命令：按分数倒序取区间")
    void zSetOperations() {
        String key = PREFIX + "zset";
        proxy.zAdd(key, 1D, "low");
        proxy.zAdd(key, 9D, "high");

        assertThat(proxy.zRevRange(key, 0, -1)).containsExactly("high", "low");
        assertThat(proxy.zRevRange(PREFIX + "emptyZset", 0, -1)).isEmpty();
    }

    @Test
    @DisplayName("按键模式扫描与批量删除")
    void keysAndDelete() {
        proxy.setObject(PREFIX + "k1", "v");
        proxy.setObject(PREFIX + "k2", "v");

        Set<String> keys = proxy.getKeys(PREFIX + "k*");
        assertThat(keys).contains(PREFIX + "k1", PREFIX + "k2");

        assertThat(proxy.delete(PREFIX + "k1", PREFIX + "k2")).isEqualTo(2L);
        assertThat(proxy.exists(PREFIX + "k1")).isFalse();
    }

    @Test
    @DisplayName("Lua 脚本求值：首次编译并缓存，二次直接复用")
    void evalScript() {
        Long first = proxy.evalScript("return 1", Collections.singletonList(PREFIX + "lua"), Collections.emptyList(), Long.class);
        assertThat(first).isEqualTo(1L);

        // 第二次走 SCRIPT_CACHE 命中分支
        SwakScript<Long> script = proxy.scriptLoad("return 2", Long.class);
        assertThat(proxy.evalScript(script, Collections.singletonList(PREFIX + "lua"), Collections.emptyList())).isEqualTo(2L);
        assertThat(proxy.evalScript(script, Collections.singletonList(PREFIX + "lua"), Collections.emptyList())).isEqualTo(2L);
    }

    @Test
    @DisplayName("RedisTemplate 为空时初始化直接失败")
    void nullTemplateRejected() {
        assertThatThrownBy(() -> new SimpleRedisCacheProxy(null).afterPropertiesSet())
                .isInstanceOf(ArgumentException.class)
                .hasMessageContaining("RedisTemplate");
    }

    private static boolean reachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(HOST, PORT), 1500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
