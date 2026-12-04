package com.swak.test.common.timer;

import com.swak.common.timer.CycleTask;
import com.swak.common.timer.Timeout;
import com.swak.common.timer.Timer;
import com.swak.common.timer.TimerTask;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link CycleTask} 的重复投递、取消与错误策略回归。
 * <p>
 * 用假的 {@link Timeout}/{@link Timer} 记录「重投」调用，不依赖真实时间轮，
 * 因此断言的是「有没有重新投递、投递的参数是什么」，结果与机器速度无关。
 */
@DisplayName("CycleTask 周期任务")
class CycleTaskTest {

    @Test
    @DisplayName("run：正常执行后按 tick/timeUnit 重投自己")
    void reputAfterSuccess() throws Exception {
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        CountingTask task = new CountingTask(1, TimeUnit.SECONDS);
        timeout.task = task;

        task.run(timeout);

        assertThat(task.invokeCount()).isEqualTo(1);
        assertThat(timer.scheduled).hasSize(1);
        assertThat(timer.scheduled.get(0)[0]).isSameAs(task);
        assertThat(timer.scheduled.get(0)[1]).isEqualTo(1L);
        assertThat(timer.scheduled.get(0)[2]).isEqualTo(TimeUnit.SECONDS);
    }

    @Test
    @DisplayName("run：invoke 抛异常且 onError 返回 true 时仍重投")
    void reputAfterError() throws Exception {
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        CountingTask task = new CountingTask(2, TimeUnit.MINUTES) {
            @Override
            protected void invoke() {
                throw new IllegalStateException("boom");
            }
        };
        timeout.task = task;

        task.run(timeout);

        assertThat(task.errorCount()).isEqualTo(1);
        assertThat(timer.scheduled).as("默认 onError 返回 true，应继续重投").hasSize(1);
    }

    @Test
    @DisplayName("run：onError 返回 false 时停止重投（熔断）")
    void stopWhenOnErrorReturnsFalse() throws Exception {
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        CountingTask task = new CountingTask(1, TimeUnit.SECONDS) {
            @Override
            protected void invoke() {
                throw new IllegalStateException("boom");
            }

            @Override
            protected boolean onError(Exception e) {
                super.onError(e);
                return false;
            }
        };
        timeout.task = task;

        task.run(timeout);

        assertThat(task.errorCount()).isEqualTo(1);
        assertThat(timer.scheduled).isEmpty();
    }

    @Test
    @DisplayName("run：invoke 内部调用 cancel 后不再重投")
    void noReputWhenCancelledDuringInvoke() throws Exception {
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        CountingTask task = new CountingTask(1, TimeUnit.SECONDS) {
            @Override
            protected void invoke() {
                cancel();
            }
        };
        timeout.task = task;

        task.run(timeout);

        assertThat(task.isCancelled()).isTrue();
        assertThat(timer.scheduled).isEmpty();
    }

    @Test
    @DisplayName("run：未配置 tick/timeUnit 时重投抛 IllegalArgumentException")
    void reprotRequiresTickAndUnit() {
        CountingTask task = new CountingTask();
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        timeout.task = task;

        assertThatThrownBy(() -> task.run(timeout)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> task.run(null)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test
    @DisplayName("reput：时间轮已停止或任务已取消时不重投")
    void skipReputWhenTimerStoppedOrTimeoutCancelled() throws Exception {
        FakeTimer stoppedTimer = new FakeTimer();
        stoppedTimer.stop = true;
        CountingTask a = new CountingTask(1, TimeUnit.SECONDS);
        FakeTimeout timeoutA = new FakeTimeout(stoppedTimer);
        timeoutA.task = a;

        a.run(timeoutA);
        assertThat(stoppedTimer.scheduled).isEmpty();

        FakeTimer liveTimer = new FakeTimer();
        CountingTask b = new CountingTask(1, TimeUnit.SECONDS);
        FakeTimeout timeoutB = new FakeTimeout(liveTimer);
        timeoutB.task = b;
        timeoutB.cancelled = true;

        b.run(timeoutB);
        assertThat(liveTimer.scheduled).isEmpty();
    }

    @Test
    @DisplayName("config/start/cancel：两个重载都改状态并影响 isCancelled")
    void configAndStartCancel() {
        CountingTask task = new CountingTask();

        assertThat(task.config(Integer.valueOf(5), TimeUnit.SECONDS, true)).isSameAs(task);
        assertThat(task.isCancelled()).isFalse();
        assertThat(task.config(Integer.valueOf(5), TimeUnit.SECONDS, false)).isSameAs(task);
        assertThat(task.isCancelled()).isTrue();

        assertThat(task.config(Long.valueOf(7L), TimeUnit.MILLISECONDS, true)).isSameAs(task);
        assertThat(task.isCancelled()).isFalse();

        task.cancel();
        assertThat(task.isCancelled()).isTrue();
        task.start();
        assertThat(task.isCancelled()).isFalse();
    }

    @Test
    @DisplayName("config 之后用配置的 tick 重投")
    void configThenReput() throws Exception {
        FakeTimer timer = new FakeTimer();
        FakeTimeout timeout = new FakeTimeout(timer);
        CountingTask task = new CountingTask();
        task.config(3, TimeUnit.HOURS, true);
        timeout.task = task;

        task.run(timeout);

        assertThat(timer.scheduled).hasSize(1);
        assertThat(timer.scheduled.get(0)[1]).isEqualTo(3L);
        assertThat(timer.scheduled.get(0)[2]).isEqualTo(TimeUnit.HOURS);
    }

    // ---------------------------------------------------------------- fakes

    private static class CountingTask extends CycleTask {

        private final AtomicInteger invokeCount = new AtomicInteger();
        private final AtomicInteger errorCount = new AtomicInteger();

        CountingTask() {
        }

        CountingTask(long tick, TimeUnit unit) {
            super(tick, unit);
        }

        @Override
        protected void invoke() {
            invokeCount.incrementAndGet();
        }

        @Override
        protected boolean onError(Exception e) {
            errorCount.incrementAndGet();
            return super.onError(e);
        }

        int invokeCount() {
            return invokeCount.get();
        }

        int errorCount() {
            return errorCount.get();
        }
    }

    private static final class FakeTimer implements Timer {

        private final List<Object[]> scheduled = new ArrayList<>();

        private boolean stop;

        @Override
        public Timeout newTimeout(TimerTask task, long delay, TimeUnit unit) {
            scheduled.add(new Object[]{task, delay, unit});
            return null;
        }

        @Override
        public Set<Timeout> stop() {
            stop = true;
            return new LinkedHashSet<>();
        }

        @Override
        public boolean isStop() {
            return stop;
        }
    }

    private static final class FakeTimeout implements Timeout {

        private final FakeTimer timer;

        private TimerTask task;

        private boolean cancelled;

        private FakeTimeout(FakeTimer timer) {
            this.timer = timer;
        }

        @Override
        public Timer timer() {
            return timer;
        }

        @Override
        public TimerTask task() {
            return task;
        }

        @Override
        public boolean isExpired() {
            return false;
        }

        @Override
        public boolean isCancelled() {
            return cancelled;
        }

        @Override
        public boolean cancel() {
            if (cancelled) {
                return false;
            }
            cancelled = true;
            return true;
        }
    }
}
