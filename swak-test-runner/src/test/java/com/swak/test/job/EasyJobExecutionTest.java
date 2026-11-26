package com.swak.test.job;

import com.swak.common.dto.Response;
import com.swak.core.environment.SystemEnvironmentConfigurable;
import com.swak.core.support.SpringBeanFactory;
import com.swak.easyjob.EasyJobConfig;
import com.swak.easyjob.EasyJobContext;
import com.swak.easyjob.EasyJobHandler;
import com.swak.easyjob.EasyJobTrigger;
import com.swak.easyjob.EasyScheduledConfigurerFactory;
import com.swak.easyjob.JobScheduleHandler;
import com.swak.easyjob.JobTriggerPoolHandler;
import com.swak.easyjob.annotation.EasyJobInfo;
import com.swak.easyjob.annotation.EasyJobTask;
import com.swak.easyjob.mapper.EasyJobMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.Date;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.BooleanSupplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 任务触发链路用例：{@link EasyJobTrigger}（分布式）、{@code EasyJobTask}（本地）、
 * {@link JobTriggerPoolHandler}（线程池）以及 {@link JobScheduleHandler} 的时间推算。
 * <p>
 * 三个类的取 bean 都走 {@link SpringBeanFactory} 静态上下文，因此这里自建一个只含
 * {@link EasyJobHandler} 的轻量上下文，用完即摘掉，避免污染其它用例。
 */
@DisplayName("EasyJob 触发链路")
class EasyJobExecutionTest {

    private final AtomicInteger okCount = new AtomicInteger();
    private final AtomicInteger failCount = new AtomicInteger();
    private final AtomicReference<EasyJobContext> lastContext = new AtomicReference<>();

    private GenericApplicationContext applicationContext;
    private JobScheduleHandler scheduleHandler;
    private EasyJobMapper mapper;

    @BeforeEach
    void setUp() {
        applicationContext = new GenericApplicationContext();
        applicationContext.registerBean("okHandler", EasyJobHandler.class, () -> context -> {
            lastContext.set(context);
            okCount.incrementAndGet();
            return Response.success();
        });
        applicationContext.registerBean("failHandler", EasyJobHandler.class, () -> context -> {
            failCount.incrementAndGet();
            return Response.fail(500, "boom");
        });
        applicationContext.registerBean("boomHandler", EasyJobHandler.class, () -> context -> {
            throw new IllegalStateException("handler blew up");
        });
        applicationContext.refresh();
        new SpringBeanFactory().setApplicationContext(applicationContext);

        EasyJobConfig config = new EasyJobConfig();
        config.setAppName("unit-app");
        config.setJdbcTemplate(mock(JdbcTemplate.class));
        EasyScheduledConfigurerFactory factory = new EasyScheduledConfigurerFactory(config, new SystemEnvironmentConfigurable("com.swak.test"));
        factory.setBeanClassLoader(getClass().getClassLoader());
        factory.setBeanFactory(new DefaultListableBeanFactory());

        mapper = mock(EasyJobMapper.class);
        scheduleHandler = new JobScheduleHandler(config, mapper, factory);
    }

    @AfterEach
    void tearDown() {
        new SpringBeanFactory().setApplicationContext(null);
        applicationContext.close();
    }

    @Test
    @DisplayName("cron / fixedRate / 未知类型的时间推算")
    void generateNextValidTime() throws Exception {
        Date from = new Date(1_700_000_000_000L);
        EasyJobInfo cron = EasyJobInfo.builder().scheduleType("cron").scheduleConf("0 0/5 * * * ?").build();
        Date nextCron = JobScheduleHandler.generateNextValidTime(cron, from);
        assertThat(nextCron).isAfter(from);
        // cron 是整 5 分钟触发，误差不会超过 5 分钟
        assertThat(nextCron.getTime() - from.getTime()).isLessThanOrEqualTo(5 * 60_000L);

        EasyJobInfo rate = EasyJobInfo.builder().scheduleType("rate").scheduleConf("30").build();
        assertThat(JobScheduleHandler.generateNextValidTime(rate, from)).isEqualTo(new Date(from.getTime() + 30_000L));

        EasyJobInfo unknown = EasyJobInfo.builder().scheduleType("daily").scheduleConf("1").build();
        assertThat(JobScheduleHandler.generateNextValidTime(unknown, from)).isNull();

        EasyJobInfo badCron = EasyJobInfo.builder().scheduleType("cron").scheduleConf("not-a-cron").build();
        assertThatThrownBy(() -> JobScheduleHandler.generateNextValidTime(badCron, from))
                .isInstanceOf(Exception.class);
    }

    @Test
    @DisplayName("表达式解析委托给 configurer 工厂")
    void resolveDelegation() {
        assertThat(scheduleHandler.resolveAsBoolean("")).isTrue();
        assertThat(scheduleHandler.resolveAsBoolean("1")).isTrue();
        assertThat(scheduleHandler.resolveAsBoolean("0")).isFalse();
        assertThat(scheduleHandler.resolveExpression("#{2}")).isEqualTo(2);
    }

    @Test
    @DisplayName("分布式触发：成功、失败与 handler 缺失")
    void processTrigger() {
        EasyJobTrigger trigger = new EasyJobTrigger(scheduleHandler);

        trigger.processTrigger(job("ok-1", "okHandler", "a,b"));
        assertThat(okCount).hasValue(1);
        assertThat(lastContext.get().getJobName()).isEqualTo("ok-1");
        assertThat(lastContext.get().getParams()).containsExactly("a", "b");
        assertThat(lastContext.get().getShardingCount()).isEqualTo(1);

        // 业务返回失败只记日志，不抛出
        trigger.processTrigger(job("fail-1", "failHandler", null));
        assertThat(failCount).hasValue(1);

        // bean 不存在时静默跳过
        trigger.processTrigger(job("gone", "notExistsHandler", null));
        assertThat(okCount).hasValue(1);
        assertThat(failCount).hasValue(1);
    }

    @Test
    @DisplayName("本地任务按 enabled 开关决定是否执行")
    void localTaskRun() {
        new EasyJobTask(job("local-1", "okHandler", "x"), scheduleHandler).run();
        assertThat(okCount).hasValue(1);

        EasyJobInfo disabled = job("local-2", "okHandler", null);
        disabled.setScheduleEnabled("0");
        new EasyJobTask(disabled, scheduleHandler).run();
        assertThat(okCount).hasValue(1);

        new EasyJobTask(job("local-3", "notExistsHandler", null), scheduleHandler).run();
        assertThat(okCount).hasValue(1);

        // 业务返回失败只记 warn，不影响调度线程
        new EasyJobTask(job("local-4", "failHandler", null), scheduleHandler).run();
        assertThat(failCount).hasValue(1);
    }

    @Test
    @DisplayName("触发线程池：存在、关闭与任务不存在")
    void triggerPool() {
        when(mapper.findByJobName("pool-ok")).thenReturn(job("pool-ok", "okHandler", null));
        EasyJobInfo disabled = job("pool-disabled", "okHandler", null);
        disabled.setScheduleEnabled("false");
        when(mapper.findByJobName("pool-disabled")).thenReturn(disabled);
        when(mapper.findByJobName("pool-missing")).thenReturn(null);
        when(mapper.findByJobName("pool-boom")).thenReturn(job("pool-boom", "boomHandler", null));

        JobTriggerPoolHandler pool = new JobTriggerPoolHandler(scheduleHandler, mapper);
        pool.start();
        try {
            pool.trigger("pool-ok");
            await(() -> okCount.get() == 1);

            pool.trigger("pool-disabled");
            pool.trigger("pool-missing");
            // handler 本身抛异常时只能被线程池吞掉，不能影响后续触发
            pool.trigger("pool-boom");
            pause();
            assertThat(okCount).hasValue(1);
        } finally {
            pool.stop();
        }
    }

    private static EasyJobInfo job(String jobName, String handler, String params) {
        return EasyJobInfo.builder()
                .id(1)
                .appName("unit-app")
                .jobName(jobName)
                .executorHandler(handler)
                .executorParam(params)
                .shardingNum(0)
                .shardingCount(1)
                .scheduleType("cron")
                .scheduleConf("0 0/5 * * * ?")
                .build();
    }

    /** 轮询等待最多 2 秒，条件满足即返回；用于线程池异步执行。 */
    private static void await(BooleanSupplier condition) {
        long deadline = System.currentTimeMillis() + 2_000;
        while (System.currentTimeMillis() < deadline) {
            if (condition.getAsBoolean()) {
                return;
            }
            try {
                Thread.sleep(20);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    /** 给线程池留出执行窗口，用于验证「不该执行」的分支。 */
    private static void pause() {
        try {
            Thread.sleep(300);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
