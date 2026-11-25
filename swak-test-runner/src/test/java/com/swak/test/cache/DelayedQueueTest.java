package com.swak.test.cache;

import com.swak.cache.queue.DelayEvent;
import com.swak.cache.queue.DelayedQueueHandler;
import com.swak.cache.queue.DelayedQueueListener;
import com.swak.cache.queue.RedissonDelayedQueueManager;
import com.swak.cache.spi.DelayedConfigurer;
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
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Redisson 延迟队列真库用例：队列复用、事件投递与监听回调、订阅线程启停。
 */
@DisplayName("Redisson 延迟队列")
class DelayedQueueTest {

    private static final String HOST = System.getProperty("swak.test.redis.host", "127.0.0.1");
    private static final int PORT = Integer.parseInt(System.getProperty("swak.test.redis.port", "6379"));
    private static final String PREFIX = "swak-test-delayed-";

    private static RedissonClient client;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 Redis 不可用，跳过延迟队列用例");
        Config config = new Config();
        config.useSingleServer().setAddress("redis://" + HOST + ":" + PORT);
        client = Redisson.create(config);
    }

    @AfterAll
    static void tearDown() {
        if (client != null) {
            client.getKeys().deleteByPattern(PREFIX + "*");
            client.shutdown();
        }
    }

    @Test
    @DisplayName("同名队列复用实例，不同名互不影响")
    void createQueueIsIdempotent() {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        try {
            DelayedQueueHandler first = manager.createQueue(PREFIX + "same");
            DelayedQueueHandler second = manager.createQueue(PREFIX + "same");
            assertThat(first).isSameAs(second);

            assertThat(manager.getDelayedQueue(PREFIX + "same")).isSameAs(first);
            assertThat(manager.getDelayedQueue(PREFIX + "other")).isNotSameAs(first);

            assertThat(manager.getClient()).isSameAs(client);
            assertThat(manager.priority()).isZero();
        } finally {
            manager.getClient().getKeys().deleteByPattern(PREFIX + "*");
        }
    }

    @Test
    @DisplayName("事件入队后按延迟时间出队")
    void addAndPoll() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        try {
            DelayedQueueHandler handler = manager.createQueue(PREFIX + "poll");
            DelayEvent<String> event = new DelayEvent<>("payload");
            assertThat(handler.add(event, 100, TimeUnit.MILLISECONDS)).isTrue();

            DelayEvent<?> polled = handler.poll(5, TimeUnit.SECONDS);
            assertThat(polled).isNotNull();
            assertThat(polled.getData()).isEqualTo("payload");

            // 队列已空
            assertThat(handler.poll()).isNull();
        } finally {
            manager.getClient().getKeys().deleteByPattern(PREFIX + "*");
        }
    }

    @Test
    @DisplayName("take 能取到已到期的事件")
    void takeReturnsEvent() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        try {
            DelayedQueueHandler handler = manager.createQueue(PREFIX + "take");
            assertThat(handler.add(new DelayEvent<>("taken"), 0, TimeUnit.MILLISECONDS)).isTrue();

            ExecutorService pool = Executors.newSingleThreadExecutor();
            try {
                DelayEvent<?> taken = pool.submit(() -> handler.take()).get(5, TimeUnit.SECONDS);
                assertThat(taken).isNotNull();
                assertThat(taken.getData()).isEqualTo("taken");
            } finally {
                pool.shutdownNow();
            }

            // remove 对已出队的事件返回 false
            assertThat(handler.remove(new DelayEvent<>("not-there"))).isFalse();
        } finally {
            manager.getClient().getKeys().deleteByPattern(PREFIX + "*");
        }
    }

    @Test
    @DisplayName("监听器按优先级排序后回调，重复注册按类型去重")
    void listenersDispatch() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        try {
            List<String> calls = new CopyOnWriteArrayList<>();
            CountDownLatch latch = new CountDownLatch(2);

            // 注册表按 listener 的 Class 去重，所以两个监听器必须是不同实现类
            DelayedQueueListener low = new LowPriorityListener(calls, latch);
            DelayedQueueListener high = new HighPriorityListener(calls, latch);

            String name = PREFIX + "listener";
            manager.addListeners(name, low, high);
            DelayedQueueHandler handler = manager.getDelayedQueue(name);
            handler.addListeners(low);

            handler.onSubscribe(new DelayEvent<>("e1"));
            assertThat(latch.await(5, TimeUnit.SECONDS)).isTrue();
            assertThat(calls).containsExactly("high", "low");

            // 空事件或没有监听器时直接返回
            handler.onSubscribe(null);
        } finally {
            manager.getClient().getKeys().deleteByPattern(PREFIX + "*");
        }
    }

    @Test
    @DisplayName("订阅线程按需启停，空队列名不做任何事")
    void subscribeLifecycle() throws Exception {
        RedissonDelayedQueueManager manager = new RedissonDelayedQueueManager(client);
        try {
            // 没有队列名时直接返回
            manager.onMultiSubscribe(50);

            manager.createQueue(PREFIX + "sub");
            manager.onMultiSubscribe(50, PREFIX + "sub");
            Thread.sleep(100);
            manager.stop();

            // 再次启停：started 已复位
            manager.onSubscribe(100);
            Thread.sleep(100);
            manager.stop();

            // 重复 stop 不应阻塞
            manager.stop();
        } finally {
            manager.getClient().getKeys().deleteByPattern(PREFIX + "*");
        }
    }

    @Test
    @DisplayName("自定义 Executor 优先生效，未提供时回落到默认线程池")
    void initializeExecutorBranches() {
        ProbeManager manager = new ProbeManager(client);
        Executor custom = Executors.newSingleThreadExecutor();
        try {
            DelayedConfigurer configurer = new DelayedConfigurer() {
                @Override
                public Executor getDelayedExecutor() {
                    return custom;
                }
            };
            assertThat(manager.probeExecutor(configurer)).isSameAs(custom);
            assertThat(manager.probeExecutor(new DelayedConfigurer() {
            })).isInstanceOf(ThreadPoolExecutor.class);
            assertThat(manager.probeExecutor(null)).isInstanceOf(ThreadPoolExecutor.class);
        } finally {
            ((java.util.concurrent.ExecutorService) custom).shutdownNow();
        }
    }

    /**
     * 暴露 protected 的 executor 初始化逻辑，覆盖「自定义」与「默认」两条分支。
     */
    static class ProbeManager extends RedissonDelayedQueueManager {
        ProbeManager(RedissonClient redissonClient) {
            super(redissonClient);
        }

        Executor probeExecutor(DelayedConfigurer configurer) {
            return initializeExecutor(configurer);
        }
    }

    abstract static class RecordingListener implements DelayedQueueListener {
        private final String label;
        private final int priority;
        final List<String> calls;
        final CountDownLatch latch;

        RecordingListener(String label, int priority, List<String> calls, CountDownLatch latch) {
            this.label = label;
            this.priority = priority;
            this.calls = calls;
            this.latch = latch;
        }

        @Override
        public int priority() {
            return priority;
        }

        @Override
        public void onSubscribe(DelayEvent<?> delayEvent, DelayedQueueHandler handler) {
            calls.add(label);
            latch.countDown();
        }
    }

    static class HighPriorityListener extends RecordingListener {
        HighPriorityListener(List<String> calls, CountDownLatch latch) {
            super("high", 1, calls, latch);
        }
    }

    static class LowPriorityListener extends RecordingListener {
        LowPriorityListener(List<String> calls, CountDownLatch latch) {
            super("low", 200, calls, latch);
        }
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
