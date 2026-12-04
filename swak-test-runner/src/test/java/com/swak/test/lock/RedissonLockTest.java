package com.swak.test.lock;

import com.swak.lock.config.LockProperties;
import com.swak.lock.sync.RedissonLock;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.Config;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link RedissonLock} 真 Redis 用例：锁路径前缀、重入、超时放弃、重复释放与异常降级。
 */
@DisplayName("Redisson 分布式锁")
class RedissonLockTest {

    private static final String HOST = System.getProperty("swak.test.redis.host", "127.0.0.1");
    private static final int PORT = Integer.parseInt(System.getProperty("swak.test.redis.port", "6379"));

    private static RedissonClient client;
    private static RedissonLock redissonLock;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 Redis 不可用，跳过 Redisson 锁用例");
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + HOST + ":" + PORT);
        client = Redisson.create(config);

        LockProperties properties = new LockProperties();
        properties.setNamespace("swak-test-lock");
        redissonLock = new RedissonLock(client, properties);
    }

    @AfterAll
    static void tearDown() {
        if (client != null) {
            client.shutdown();
        }
    }

    @Test
    @DisplayName("加锁后 Redis 里出现带命名空间的键，解锁后释放")
    void acquireAndRelease() {
        assertThat(redissonLock.acquireLock("rd-basic")).isTrue();
        assertThat(client.getKeys().countExists("swak-test-lock.rd-basic")).isGreaterThan(0L);

        redissonLock.releaseLock("rd-basic");
        assertThat(client.getKeys().countExists("swak-test-lock.rd-basic")).isZero();
    }

    @Test
    @DisplayName("同一线程可重入，重复释放不抛异常")
    void reentrantAndDoubleRelease() {
        assertThat(redissonLock.acquireLock("rd-reentrant")).isTrue();
        assertThat(redissonLock.acquireLock("rd-reentrant", 1, TimeUnit.SECONDS)).isTrue();

        redissonLock.releaseLock("rd-reentrant");
        redissonLock.releaseLock("rd-reentrant");
        // 已完全释放，再次释放会走 IllegalMonitorStateException 的忽略分支
        redissonLock.releaseLock("rd-reentrant");
    }

    @Test
    @DisplayName("其它线程持有锁时，超时获取返回 false")
    void tryLockTimeout() throws Exception {
        assertThat(redissonLock.acquireLock("rd-contention")).isTrue();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> other = pool.submit(() -> redissonLock.acquireLock("rd-contention", 200, TimeUnit.MILLISECONDS));
            assertThat(other.get(10, TimeUnit.SECONDS)).isFalse();
        } finally {
            pool.shutdownNow();
            redissonLock.releaseLock("rd-contention");
        }
    }

    @Test
    @DisplayName("带租期的获取到期后自动释放")
    void tryLockWithLeaseTime() throws Exception {
        assertThat(redissonLock.acquireLock("rd-lease", 1, 1, TimeUnit.SECONDS)).isTrue();
        assertThat(client.getKeys().countExists("swak-test-lock.rd-lease")).isGreaterThan(0L);

        long deadline = System.currentTimeMillis() + 5000;
        while (client.getKeys().countExists("swak-test-lock.rd-lease") > 0 && System.currentTimeMillis() < deadline) {
            Thread.sleep(100);
        }
        assertThat(client.getKeys().countExists("swak-test-lock.rd-lease")).isZero();
    }

    @Test
    @DisplayName("空 lockId 的异常被吞成 false，deleteLock 是空操作")
    void invalidLockIdAndDelete() {
        // parseLockId 抛的 IllegalArgumentException 落在 acquireLock 的 catch 里，
        // 未开启 ignoreLockingExceptions 时表现为 false
        assertThat(redissonLock.acquireLock("")).isFalse();

        assertThat(redissonLock.acquireLock("rd-delete")).isTrue();
        redissonLock.deleteLock("rd-delete");
        // deleteLock 对 Redisson 是 noop，锁仍在，需要显式释放
        redissonLock.releaseLock("rd-delete");
    }

    @Test
    @DisplayName("客户端不可用时按 ignoreLockingExceptions 决定是否放行")
    void failureHonoursIgnoreLockingExceptions() {
        // 另起一个客户端再关掉，模拟会话不可用；getLock 会抛 IllegalStateException
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + HOST + ":" + PORT);
        RedissonClient broken = Redisson.create(config);
        broken.shutdown();

        LockProperties strict = new LockProperties();
        strict.setNamespace("swak-test-lock");
        strict.setIgnoreLockingExceptions(false);
        RedissonLock brokenLock = new RedissonLock(broken, strict);
        assertThat(brokenLock.acquireLock("rd-broken")).isFalse();

        strict.setIgnoreLockingExceptions(true);
        assertThat(brokenLock.acquireLock("rd-broken")).isTrue();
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
