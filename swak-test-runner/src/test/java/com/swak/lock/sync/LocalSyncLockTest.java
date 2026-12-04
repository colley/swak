package com.swak.lock.sync;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LocalSyncLock} 纯内存用例：重入、超时、租期自动释放。
 */
@DisplayName("本地分布式锁")
class LocalSyncLockTest {

    private final LocalSyncLock lock = new LocalSyncLock();

    @Test
    @DisplayName("获取后释放，同一线程可重入")
    void acquireAndReentrant() {
        assertThat(lock.acquireLock("local-basic")).isTrue();
        assertThat(lock.acquireLock("local-basic", 1, TimeUnit.SECONDS)).isTrue();
        assertThat(lock.cache().getIfPresent("local-basic")).isNotNull();

        lock.releaseLock("local-basic");
        lock.releaseLock("local-basic");
        assertThat(lock.acquireLock("local-basic")).isTrue();
        lock.releaseLock("local-basic");
    }

    @Test
    @DisplayName("其它线程占用时，带超时的获取返回 false")
    void tryLockTimeout() throws Exception {
        assertThat(lock.acquireLock("local-contention")).isTrue();
        ExecutorService pool = Executors.newSingleThreadExecutor();
        try {
            Future<Boolean> other = pool.submit(() -> lock.acquireLock("local-contention", 200, TimeUnit.MILLISECONDS));
            assertThat(other.get(5, TimeUnit.SECONDS)).isFalse();
        } finally {
            pool.shutdownNow();
            lock.releaseLock("local-contention");
        }
    }

    @Test
    @DisplayName("带租期的获取会安排自动释放任务，释放锁时撤掉任务")
    void leaseScheduling() throws Exception {
        assertThat(lock.acquireLock("local-lease", 1, 60, TimeUnit.SECONDS)).isTrue();
        assertThat(lock.scheduledFutures()).containsKey("local-lease");

        lock.releaseLock("local-lease");
        assertThat(lock.scheduledFutures()).doesNotContainKey("local-lease");
    }

    @Test
    @DisplayName("租期到期后锁被自动删除")
    void leaseExpiryInvalidatesLock() throws Exception {
        assertThat(lock.acquireLock("local-expire", 1, 50, TimeUnit.MILLISECONDS)).isTrue();
        assertThat(lock.cache().getIfPresent("local-expire")).isNotNull();

        long deadline = System.currentTimeMillis() + 3000;
        while (lock.cache().getIfPresent("local-expire") != null && System.currentTimeMillis() < deadline) {
            Thread.sleep(20);
        }
        assertThat(lock.cache().getIfPresent("local-expire")).isNull();

        // 清理：调度任务里的 deleteLock 已经执行过
        lock.deleteLock("local-expire");
    }

    @Test
    @DisplayName("未获取过的锁释放/删除都是空操作")
    void releaseUnknownLock() {
        lock.releaseLock("local-unknown");
        lock.deleteLock("local-unknown");
        assertThat(lock.cache().getIfPresent("local-unknown")).isNull();
    }
}
