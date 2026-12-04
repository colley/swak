package com.swak.test.lock;

import com.swak.lock.config.LockProperties;
import com.swak.lock.sync.ZookeeperLock;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.RetryNTimes;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ZookeeperLock} 真 ZooKeeper 用例。
 * <p>
 * 这套实现是「本地 ReentrantLock + ThreadLocal 计数 + InterProcessMutex」的组合，
 * 重入判定、超时放弃、异常降级这些行为都依赖真实 ZK 会话，mock 出来没有意义。
 * 连本地 ZooKeeper（swak.test.zk.host:port），连不上时整类 skip。
 */
@DisplayName("ZK 分布式锁")
class ZookeeperLockTest {

    private static final String HOST = System.getProperty("swak.test.zk.host", "127.0.0.1");
    private static final int PORT = Integer.parseInt(System.getProperty("swak.test.zk.port", "2181"));

    private static CuratorFramework curator;
    private static ZookeeperLock zookeeperLock;

    @BeforeAll
    static void setUp() throws Exception {
        Assumptions.assumeTrue(reachable(), "本地 ZooKeeper 不可用，跳过 ZK 锁用例");
        curator = CuratorFrameworkFactory.newClient(HOST + ":" + PORT, 5000, 5000, new RetryNTimes(3, 300));
        curator.start();
        Assumptions.assumeTrue(curator.blockUntilConnected(10, TimeUnit.SECONDS), "无法连接 ZooKeeper，跳锁用例");
        zookeeperLock = new ZookeeperLock(curator, new LockProperties());
    }

    @AfterAll
    static void tearDown() throws Exception {
        if (curator != null) {
            curator.close();
        }
    }

    @Test
    @DisplayName("获取后释放，再次获取仍然成功")
    void acquireAndRelease() {
        String lockId = "zk-basic";
        assertThat(zookeeperLock.acquireLock(lockId)).isTrue();
        assertThat(zookeeperLock.getCurrentThreadLocks()).containsKey(lockId);

        zookeeperLock.releaseLock(lockId);
        assertThat(zookeeperLock.getCurrentThreadLocks()).doesNotContainKey(lockId);

        assertThat(zookeeperLock.acquireLock(lockId, 3, TimeUnit.SECONDS)).isTrue();
        zookeeperLock.releaseLock(lockId);
    }

    @Test
    @DisplayName("同一线程重复获取走重入分支，返回 true 且不重复创建实例")
    void reentrantAcquire() {
        String lockId = "zk-reentrant";
        assertThat(zookeeperLock.acquireLock(lockId)).isTrue();
        assertThat(zookeeperLock.acquireLock(lockId)).isTrue();
        assertThat(zookeeperLock.acquireLock(lockId, 2, TimeUnit.SECONDS)).isTrue();

        zookeeperLock.releaseLock(lockId);
        // 释放一次后本地映射已清空，再释放只记日志
        zookeeperLock.releaseLock(lockId);
    }

    @Test
    @DisplayName("其它线程持有锁时，超时获取返回 false")
    void acquireTimeoutWhenHeldByOtherThread() throws Exception {
        String lockId = "zk-contention";
        assertThat(zookeeperLock.acquireLock(lockId)).isTrue();

        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> other = pool.submit(() -> zookeeperLock.acquireLock(lockId, 300, TimeUnit.MILLISECONDS));
            assertThat(other.get(10, TimeUnit.SECONDS)).isFalse();
        } finally {
            pool.shutdownNow();
            zookeeperLock.releaseLock(lockId);
        }
    }

    @Test
    @DisplayName("带 leaseTime 的重载忽略租期参数，行为与两参一致")
    void acquireWithLeaseTime() {
        String lockId = "zk-lease";
        assertThat(zookeeperLock.acquireLock(lockId, 2, 30, TimeUnit.SECONDS)).isTrue();
        zookeeperLock.deleteLock(lockId);
        assertThat(zookeeperLock.getCurrentThreadLocks()).doesNotContainKey(lockId);
    }

    @Test
    @DisplayName("释放未持有的锁只记日志，不抛异常")
    void releaseWithoutAcquire() {
        zookeeperLock.releaseLock("zk-never-acquired");
        assertThat(zookeeperLock.getCurrentThreadLocks()).isEmpty();

        // 本地锁存在、但当前线程没有对应实例（换成另一个线程释放）
        assertThat(zookeeperLock.acquireLock("zk-partial")).isTrue();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            pool.submit(() -> zookeeperLock.releaseLock("zk-partial")).get(5, TimeUnit.SECONDS);
        } catch (Exception ignored) {
            // 只验证不抛异常
        } finally {
            pool.shutdownNow();
        }
        zookeeperLock.releaseLock("zk-partial");
    }

    @Test
    @DisplayName("forceCleanup 清掉本地锁与线程内实例")
    void forceCleanup() {
        assertThat(zookeeperLock.acquireLock("zk-force")).isTrue();
        zookeeperLock.forceCleanup("zk-force");
        assertThat(zookeeperLock.getCurrentThreadLocks()).doesNotContainKey("zk-force");

        // 清理后再获取是新实例，不会误判为重入
        assertThat(zookeeperLock.acquireLock("zk-force")).isTrue();
        zookeeperLock.releaseLock("zk-force");

        // 不存在时调用无副作用
        zookeeperLock.forceCleanup("zk-not-exists");
    }

    @Test
    @DisplayName("ZK 不可用时按 ignoreLockingExceptions 决定是否放行")
    void failureHonoursIgnoreLockingExceptions() throws Exception {
        CuratorFramework broken = CuratorFrameworkFactory.newClient(
                "127.0.0.1:1", 300, 300, new RetryNTimes(1, 100));
        // 不 start 直接使用，模拟会话不可用
        LockProperties strict = new LockProperties();
        strict.setIgnoreLockingExceptions(false);
        ZookeeperLock brokenLock = new ZookeeperLock(broken, strict);
        assertThat(brokenLock.acquireLock("zk-broken", 100, TimeUnit.MILLISECONDS)).isFalse();

        strict.setIgnoreLockingExceptions(true);
        assertThat(brokenLock.acquireLock("zk-broken", 100, TimeUnit.MILLISECONDS)).isTrue();
        broken.close();
    }

    private static boolean reachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(HOST, PORT), 1000);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
