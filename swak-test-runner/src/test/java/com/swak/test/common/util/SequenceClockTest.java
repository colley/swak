package com.swak.test.common.util;

import com.swak.common.util.Sequence;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.net.InetAddress;
import java.net.NetworkInterface;
import java.net.UnknownHostException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link Sequence} 的时钟回拨与毫秒内序列溢出分支。
 * <p>
 * 通过子类覆写 {@code timeGen()} 把时钟变成脚本化输入，因此不依赖真实时间，
 * 也不会因为机器快慢产生偶发失败。
 */
@DisplayName("Sequence 时钟回拨与序列溢出")
class SequenceClockTest {

    /** 大于 twepoch(1519740777809) 的基准时刻，保证 (timestamp - twepoch) 为正。 */
    private static final long BASE = 1_600_000_000_000L;

    @Test
    @DisplayName("回拨 5ms 以内：等待后仍落后则抛 RuntimeException")
    void clockBackwardsWithinTolerance() {
        ClockSequence sequence = new ClockSequence();
        sequence.push(BASE, BASE - 2, BASE - 1);

        assertThat(sequence.nextId(0L, 0L)).isPositive();
        assertThatThrownBy(() -> sequence.nextId(0L, 0L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("Clock moved backwards")
                .hasMessageContaining("2 milliseconds");
    }

    @Test
    @DisplayName("回拨 5ms 以内：等待后时钟追上则正常出号")
    void clockBackwardsRecovered() {
        ClockSequence sequence = new ClockSequence();
        sequence.push(BASE, BASE - 2, BASE + 2);

        long first = sequence.nextId(0L, 0L);
        long second = sequence.nextId(0L, 0L);

        assertThat(second).isGreaterThan(first);
    }

    @Test
    @DisplayName("回拨超过 5ms：直接拒绝出号，不等待")
    void clockBackwardsBeyondTolerance() {
        ClockSequence sequence = new ClockSequence();
        sequence.push(BASE, BASE - 100);

        assertThat(sequence.nextId(0L, 0L)).isPositive();
        assertThatThrownBy(() -> sequence.nextId(0L, 0L))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("100 milliseconds");
    }

    @Test
    @DisplayName("同一毫秒内序列号写满 4095 后顺延到下一毫秒")
    void sequenceOverflowMovesToNextMillis() {
        OverflowSequence sequence = new OverflowSequence();

        long previous = 0L;
        for (int i = 0; i < 6000; i++) {
            long id = sequence.nextId(0L, 0L);
            assertThat(id).isGreaterThan(previous);
            previous = id;
        }
        assertThat(sequence.tilNextMillisCalls()).isGreaterThan(0);
        assertThat(sequence.nextId(0L, 0L)).isPositive();
    }

    @Test
    @DisplayName("tilNextMillis：循环到严格大于上一毫秒为止")
    void tilNextMillisLoops() {
        ClockSequence sequence = new ClockSequence();
        sequence.push(BASE, BASE, BASE + 1);

        assertThat(sequence.nextMillis(BASE)).isEqualTo(BASE + 1);
        assertThat(sequence.nextMillis(BASE - 1)).isEqualTo(BASE);
    }

    @Test
    @DisplayName("静态工厂辅助方法：机器号与机房号都落在合法区间")
    void staticFactories() {
        long maxWorkerId = 31L;
        long maxDatacenterId = 31L;

        assertThat(ClockSequence.maxWorkerId(1L, maxWorkerId)).isBetween(0L, maxWorkerId);
        assertThat(ClockSequence.maxWorkerId(1L, "swak", maxWorkerId)).isBetween(0L, maxWorkerId);
        assertThat(ClockSequence.datacenterId(maxDatacenterId)).isBetween(0L, maxDatacenterId);
        assertThat(ClockSequence.datacenterId("swak", maxDatacenterId)).isBetween(0L, maxDatacenterId);
        assertThat(ClockSequence.maxWorkerId(1L, "swak", maxWorkerId))
                .isEqualTo(ClockSequence.maxWorkerId(1L, "swak", maxWorkerId));
    }

    @Test
    @DisplayName("机房号：网卡取不到时退化为 1")
    void datacenterIdWithoutNetwork() throws Exception {
        InetAddress address = Mockito.mock(InetAddress.class);
        try (MockedStatic<InetAddress> inetAddress = Mockito.mockStatic(InetAddress.class);
             MockedStatic<NetworkInterface> networkInterface = Mockito.mockStatic(NetworkInterface.class)) {
            inetAddress.when(InetAddress::getLocalHost).thenReturn(address);
            networkInterface.when(() -> NetworkInterface.getByInetAddress(address)).thenReturn(null);

            assertThat(ClockSequence.datacenterId(31L)).isEqualTo(1L);
        }
    }

    @Test
    @DisplayName("机房号：按 MAC 末两字节右移 6 位取模")
    void datacenterIdFromMac() throws Exception {
        InetAddress address = Mockito.mock(InetAddress.class);
        NetworkInterface network = Mockito.mock(NetworkInterface.class);
        try (MockedStatic<InetAddress> inetAddress = Mockito.mockStatic(InetAddress.class);
             MockedStatic<NetworkInterface> networkInterface = Mockito.mockStatic(NetworkInterface.class)) {
            inetAddress.when(InetAddress::getLocalHost).thenReturn(address);
            networkInterface.when(() -> NetworkInterface.getByInetAddress(address)).thenReturn(network);
            Mockito.when(network.getHardwareAddress()).thenReturn(new byte[]{0, 1, 2, 3, 4, 5, 6});

            long id = ClockSequence.datacenterId(31L);

            assertThat(id).isBetween(0L, 31L);
        }
    }

    @Test
    @DisplayName("机房号：取本机地址失败时吞掉异常返回 0")
    void datacenterIdOnFailure() throws Exception {
        try (MockedStatic<InetAddress> inetAddress = Mockito.mockStatic(InetAddress.class)) {
            inetAddress.when(InetAddress::getLocalHost)
                    .thenThrow(new UnknownHostException("no host"));

            assertThat(ClockSequence.datacenterId(31L)).isZero();
            assertThat(ClockSequence.datacenterId("swak", 31L)).isBetween(0L, 31L);
        }
    }

    /** 时钟按脚本推进；脚本耗尽后固定返回最后一个值。 */
    private static class ClockSequence extends Sequence {

        private final Deque<Long> times = new ArrayDeque<>();

        ClockSequence() {
            super(0L, 0L);
        }

        void push(long... values) {
            for (long value : values) {
                times.add(value);
            }
        }

        @Override
        protected long timeGen() {
            return times.isEmpty() ? BASE : times.poll();
        }

        long nextMillis(long lastTimestamp) {
            return tilNextMillis(lastTimestamp);
        }

        static long maxWorkerId(long datacenterId, long maxWorkerId) {
            return Sequence.getMaxWorkerId(datacenterId, maxWorkerId);
        }

        static long maxWorkerId(long datacenterId, String factor, long maxWorkerId) {
            return Sequence.getMaxWorkerId(datacenterId, factor, maxWorkerId);
        }

        static long datacenterId(long maxDatacenterId) {
            return Sequence.getDatacenterId(maxDatacenterId);
        }

        static long datacenterId(String factor, long maxDatacenterId) {
            return Sequence.getDatacenterId(factor, maxDatacenterId);
        }
    }

    /** 时钟停在 1000，靠覆写 tilNextMillis 把时钟推进 1ms 以跳出「同一毫秒」循环。 */
    private static class OverflowSequence extends Sequence {

        private final AtomicInteger tilNextMillisCalls = new AtomicInteger();

        private volatile long now = BASE;

        OverflowSequence() {
            super(0L, 0L);
        }

        @Override
        protected long timeGen() {
            return now;
        }

        @Override
        protected long tilNextMillis(long lastTimestamp) {
            tilNextMillisCalls.incrementAndGet();
            now = lastTimestamp + 1;
            return now;
        }

        int tilNextMillisCalls() {
            return tilNextMillisCalls.get();
        }
    }
}
