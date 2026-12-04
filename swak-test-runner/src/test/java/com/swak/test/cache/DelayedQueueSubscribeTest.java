package com.swak.test.cache;

import com.swak.cache.queue.DelayEvent;
import com.swak.cache.queue.DelayedQueueHandler;
import com.swak.cache.queue.RedissonDelayedQueueManager;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RDelayedQueue;
import org.redisson.api.RedissonClient;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 延迟队列管理器的订阅与停止流程：{@link RedissonDelayedQueueManager}。
 * <p>
 * 这些分支（订阅线程循环、轮询私有方法、stop 的各条退出路径、SpinCycle 清理）都在后台线程里跑，
 * 用真 Redis 很难稳定触发，所以这里用 mock 客户端 + 反射填内部状态，逐条把路径走一遍。
 * 与 {@link DelayedQueueTest}（真 Redis）互补：那边验行为，这边验分支。
 */
@DisplayName("延迟队列订阅流程")
class DelayedQueueSubscribeTest {

    private RedissonClient client;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        client = mock(RedissonClient.class);
        doReturn(mock(RBlockingQueue.class)).when(client).getBlockingQueue(anyString());
        doReturn(mock(RDelayedQueue.class)).when(client).getDelayedQueue(any());
    }

    @Test
    @DisplayName("并发建同名队列时返回先入表的实例")
    void createQueueReturnsPreviousOnRace() {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        DelayedQueueHandler winner = mock(DelayedQueueHandler.class);

        // 模拟「另一个线程已经抢先把同名队列放进去了」
        Map<String, DelayedQueueHandler> racing = new ConcurrentHashMap<String, DelayedQueueHandler>() {
            @Override
            public DelayedQueueHandler putIfAbsent(String key, DelayedQueueHandler value) {
                return winner;
            }
        };
        ReflectionTestUtils.setField(manager, "delayedQueueHandlers", racing);

        assertThat(manager.createQueue("racing")).isSameAs(winner);
        // 走的是「已存在」分支，不会再新建 handler
        assertThat(manager.getDelayedQueue("racing")).isSameAs(winner);
    }

    @Test
    @DisplayName("单线程订阅循环：有事件就回调，队列空了就进入自旋等待")
    void singleSubscribeLoop() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        DelayedQueueHandler handler = mock(DelayedQueueHandler.class);
        DelayEvent<String> event = new DelayEvent<>("e1");
        // 第一次有事件 -> true，之后为空 -> 记入 delayedSpin，下一轮遇 containsKey 直接跳过
        doReturn(event).doReturn(null).when(handler).poll();

        manager.getDelayedQueue("single");
        ((Map<String, DelayedQueueHandler>) ReflectionTestUtils.getField(manager, "delayedQueueHandlers"))
                .put("single", handler);

        // emptyWaitMs 给大值：SpinCycle 只注册不触发，避免它在测试进程里长期自旋
        manager.onSubscribe(600);
        Thread.sleep(300);
        // 让订阅线程尽快退出，别在断言期间空转烧 CPU
        ReflectionTestUtils.setField(manager, "threadToStop", true);
        manager.stop();

        verify(handler, org.mockito.Mockito.atLeastOnce()).onSubscribe(event);
        assertThat(((Map<String, Long>) ReflectionTestUtils.getField(manager, "delayedSpin")))
                .containsKey("single");
    }

    @Test
    @DisplayName("多队列订阅线程：取到事件后回调解，空队列时被 stop 打断")
    void multiSubscribeLoop() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        DelayedQueueHandler handler = mock(DelayedQueueHandler.class);
        DelayEvent<String> event = new DelayEvent<>("e2");
        doReturn(event).doReturn(null).when(handler).poll();

        manager.getDelayedQueue("multi");
        ((Map<String, DelayedQueueHandler>) ReflectionTestUtils.getField(manager, "delayedQueueHandlers"))
                .put("multi", handler);

        // 等待时间给足，保证 stop 时订阅线程正卡在 sleep 上，走 InterruptedException 分支
        manager.onMultiSubscribe(60_000, "multi");
        Thread.sleep(200);
        manager.stop();

        verify(handler, org.mockito.Mockito.atLeastOnce()).onSubscribe(event);
    }

    @Test
    @DisplayName("没有队列名时多队列订阅直接返回，不建任何线程")
    void multiSubscribeWithoutNames() {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);

        manager.onMultiSubscribe(100);

        assertThat(((Map<?, ?>) ReflectionTestUtils.getField(manager, "subscribeThreads"))).isEmpty();
    }

    @Test
    @DisplayName("没启动过订阅线程时 stop 直接返回")
    void stopWithoutThreads() {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);

        manager.stop();

        assertThat(((Map<?, ?>) ReflectionTestUtils.getField(manager, "subscribeThreads"))).isEmpty();
    }

    @Test
    @DisplayName("stop 自身被中断时不抛异常，也不影响后续流程")
    void stopWhenInterrupted() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);

        Thread stopper = new Thread(manager::stop);
        stopper.start();
        // stop 内部先 sleep(1s)，此时打断它即可覆盖 InterruptedException 分支
        Thread.sleep(150);
        stopper.interrupt();
        stopper.join(5_000);

        assertThat(stopper.isAlive()).isFalse();
    }

    @Test
    @DisplayName("等待订阅线程 join 时被中断，异常被吞掉且 stop 正常结束")
    void joinInterrupted() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);

        CountDownLatch release = new CountDownLatch(1);
        Thread stubborn = new Thread(() -> {
            while (true) {
                try {
                    if (release.await(20, TimeUnit.MILLISECONDS)) {
                        return;
                    }
                } catch (InterruptedException ignored) {
                    // 故意不响应中断，逼 stop 在 join 上等待
                }
            }
        });
        stubborn.setDaemon(true);
        stubborn.start();

        ((Map<String, Thread>) ReflectionTestUtils.getField(manager, "subscribeThreads"))
                .put("stubborn", stubborn);

        Thread stopper = new Thread(manager::stop);
        stopper.start();
        // stop 先睡 1s 再 join，此时打断 stopper 让它进 catch
        Thread.sleep(1_400);
        stopper.interrupt();
        release.countDown();
        stopper.join(5_000);

        assertThat(stopper.isAlive()).isFalse();
    }

    @Test
    @DisplayName("私有轮询方法：未注册返回 false，取到事件返回 true，空队列返回 false")
    void pollBranches() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        DelayedQueueHandler handler = mock(DelayedQueueHandler.class);
        DelayEvent<String> event = new DelayEvent<>("polled");
        doReturn(event).doReturn(null).when(handler).poll();

        Method single = RedissonDelayedQueueManager.class.getDeclaredMethod("onSubscribe", String.class);
        Method multi = RedissonDelayedQueueManager.class.getDeclaredMethod("onWaitSubscribe", String.class);
        single.setAccessible(true);
        multi.setAccessible(true);

        // 队列没注册过：两个方法都直接返回 false
        assertThat((Boolean) single.invoke(manager, "absent")).isFalse();
        assertThat((Boolean) multi.invoke(manager, "absent")).isFalse();

        manager.getDelayedQueue("poll");
        ((Map<String, DelayedQueueHandler>) ReflectionTestUtils.getField(manager, "delayedQueueHandlers"))
                .put("poll", handler);

        assertThat((Boolean) single.invoke(manager, "poll")).isTrue();
        assertThat((Boolean) multi.invoke(manager, "poll")).isFalse();
    }

    @Test
    @DisplayName("getDelayedQueue 返回 null 时轮询方法按未命中处理")
    void pollWithNullHandler() throws Exception {
        // createQueue 永远不会返回 null，这里只能靠子类造出该防御分支
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client) {
            @Override
            public DelayedQueueHandler getDelayedQueue(String dequeName) {
                return null;
            }
        };
        ((Map<String, DelayedQueueHandler>) ReflectionTestUtils.getField(manager, "delayedQueueHandlers"))
                .put("ghost", mock(DelayedQueueHandler.class));

        Method single = RedissonDelayedQueueManager.class.getDeclaredMethod("onSubscribe", String.class);
        Method multi = RedissonDelayedQueueManager.class.getDeclaredMethod("onWaitSubscribe", String.class);
        single.setAccessible(true);
        multi.setAccessible(true);

        assertThat((Boolean) single.invoke(manager, "ghost")).isFalse();
        assertThat((Boolean) multi.invoke(manager, "ghost")).isFalse();
    }

    @Test
    @DisplayName("SpinCycle 只清理超时的自旋记录")
    void spinCycleRemovesExpiredEntries() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);

        Class<?> spinClass = Class.forName("com.swak.cache.queue.RedissonDelayedQueueManager$SpinCycle");
        Constructor<?> constructor = spinClass.getDeclaredConstructor(
                RedissonDelayedQueueManager.class, long.class, long.class);
        constructor.setAccessible(true);
        Object spin = constructor.newInstance(manager, 1_000L, 1_000L);

        Map<String, Long> delayedSpin = (Map<String, Long>) ReflectionTestUtils.getField(manager, "delayedSpin");
        delayedSpin.put("expired", System.currentTimeMillis() - 5_000);
        delayedSpin.put("fresh", System.currentTimeMillis());

        Method invoke = spinClass.getDeclaredMethod("invoke");
        invoke.setAccessible(true);
        invoke.invoke(spin);

        assertThat(delayedSpin).containsOnlyKeys("fresh");
    }
}
