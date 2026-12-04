package com.swak.test.job;

import com.swak.common.dto.Response;
import com.swak.core.environment.SystemEnvironmentConfigurable;
import com.swak.core.support.SpringBeanFactory;
import com.swak.easyjob.EasyJobConfig;
import com.swak.easyjob.EasyJobContext;
import com.swak.easyjob.EasyJobHandler;
import com.swak.easyjob.EasyScheduledConfigurerFactory;
import com.swak.easyjob.JobScheduleHandler;
import com.swak.easyjob.annotation.EasyJobInfo;
import com.swak.easyjob.annotation.SwakScheduled;
import com.swak.easyjob.mapper.EasyJobMapper;
import com.swak.easyjob.mapper.EasyJobMapperImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.support.GenericApplicationContext;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.test.util.ReflectionTestUtils;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 调度线程真库用例：预读、错过的任务、到期任务与时间轮触发。
 * <p>
 * 调度线程每轮都会对 {@code schedule_lock} 行加 {@code for update} 锁并扫描
 * {@code trigger_next_time <= now + 5s} 的任务，只有真库能完整跑通这段链路。
 */
@DisplayName("EasyJob 调度线程")
class JobSchedulerIntegrationTest {

    private static final String HOST = System.getProperty("swak.test.mysql.host", "127.0.0.1");
    private static final String PORT = System.getProperty("swak.test.mysql.port", "3306");
    private static final String USER = System.getProperty("swak.test.mysql.user", "root");
    private static final String PASSWORD = System.getProperty("swak.test.mysql.password", "123456");
    private static final String URL = "jdbc:mysql://" + HOST + ":" + PORT
            + "/swak_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&createDatabaseIfNotExist=true";

    private static final String JOB_TABLE = "t_sched_job_info";
    private static final String LOCK_TABLE = "t_sched_job_lock";
    private static final String APP = "swak-sched-app";

    private static DriverManagerDataSource dataSource;
    private static JdbcTemplate jdbcTemplate;

    private final AtomicInteger executed = new AtomicInteger();
    private GenericApplicationContext applicationContext;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 MySQL 不可用，跳过 EasyJob 调度线程用例");
        dataSource = new DriverManagerDataSource(URL, USER, PASSWORD);
        jdbcTemplate = new JdbcTemplate(dataSource);

        jdbcTemplate.execute("DROP TABLE IF EXISTS " + JOB_TABLE);
        jdbcTemplate.execute("CREATE TABLE " + JOB_TABLE + " ("
                + "id INT AUTO_INCREMENT PRIMARY KEY,"
                + "app_name VARCHAR(64) NOT NULL,"
                + "job_name VARCHAR(128) NOT NULL,"
                + "schedule_type VARCHAR(32),"
                + "schedule_conf VARCHAR(128),"
                + "executor_handler VARCHAR(128),"
                + "executor_param VARCHAR(256),"
                + "sharding_num INT DEFAULT 0,"
                + "sharding_count INT DEFAULT 1,"
                + "schedule_enabled VARCHAR(16),"
                + "trigger_last_time BIGINT DEFAULT 0,"
                + "trigger_next_time BIGINT DEFAULT 0,"
                + "UNIQUE KEY uk_app_job (app_name, job_name))");

        jdbcTemplate.execute("DROP TABLE IF EXISTS " + LOCK_TABLE);
        jdbcTemplate.execute("CREATE TABLE " + LOCK_TABLE + " ("
                + "app_name VARCHAR(64) NOT NULL,"
                + "lock_name VARCHAR(128) NOT NULL,"
                + "PRIMARY KEY (app_name, lock_name))");
    }

    @AfterAll
    static void tearDown() {
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + JOB_TABLE);
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + LOCK_TABLE);
        }
    }

    @BeforeEach
    void setUpContext() {
        jdbcTemplate.execute("TRUNCATE TABLE " + JOB_TABLE);
        jdbcTemplate.execute("TRUNCATE TABLE " + LOCK_TABLE);
        applicationContext = new GenericApplicationContext();
        applicationContext.registerBean("testHandler", EasyJobHandler.class, () -> context -> {
            executed.incrementAndGet();
            return Response.success();
        });
        applicationContext.refresh();
        new SpringBeanFactory().setApplicationContext(applicationContext);
    }

    @AfterEach
    void tearDownContext() {
        new SpringBeanFactory().setApplicationContext(null);
        applicationContext.close();
    }

    @Test
    @DisplayName("错过、到期与预读三类任务都会被触发，并回写下次触发时间")
    void scheduleLoopTriggersDueJobs() throws Exception {
        EasyJobConfig config = config();
        EasyJobMapper mapper = new EasyJobMapperImpl(config);
        mapper.initJobLockData("schedule_lock");

        long now = System.currentTimeMillis();
        mapper.register(List.of(
                // 超出预读窗口 5s：走 misfire 分支
                job("job-misfire", now - 30_000L),
                // 已到期但在预读窗口内：直接触发
                job("job-due", now - 1_000L),
                // 未到期但在预读窗口内：压入时间轮
                job("job-ring", now + 2_000L)));
        assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + JOB_TABLE, Integer.class)).isEqualTo(3);

        EasyScheduledConfigurerFactory factory = newFactory(config);
        JobScheduleHandler handler = (JobScheduleHandler) ReflectionTestUtils.getField(factory, "jobScheduleHandler");
        assertThat(handler).isNotNull();

        handler.start();
        try {
            awaitTriggers(3);
        } finally {
            handler.stop();
        }

        assertThat(executed.get()).isGreaterThanOrEqualTo(3);
        List<Long> nextTimes = jdbcTemplate.queryForList(
                "SELECT trigger_next_time FROM " + JOB_TABLE, Long.class);
        long afterStop = System.currentTimeMillis();
        assertThat(nextTimes).hasSize(3);
        // 三个任务的 cron 都是每天 3 点，触发后下次时间必须被推到未来
        assertThat(nextTimes).allMatch(next -> next > afterStop);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + JOB_TABLE + " WHERE trigger_last_time > 0", Integer.class)).isEqualTo(3);
    }

    @Test
    @DisplayName("启动时只在注册锁保护下写入分布式任务")
    void afterSingletonsInstantiatedRegistersDistributedJobs() throws Exception {
        EasyJobConfig config = config();
        EasyScheduledConfigurerFactory factory = newFactory(config);
        ApplicationContext annotatedContext = mock(ApplicationContext.class);
        when(annotatedContext.getBeansWithAnnotation(SwakScheduled.class))
                .thenReturn(Map.of("distCronJob", new DistributedCronJob()));
        factory.setApplicationContext(annotatedContext);

        JobScheduleHandler handler = (JobScheduleHandler) ReflectionTestUtils.getField(factory, "jobScheduleHandler");
        factory.afterSingletonsInstantiated();
        try {
            EasyJobInfo registered = new EasyJobMapperImpl(config).findByJobName("distCronJob0");
            assertThat(registered).isNotNull();
            assertThat(registered.getAppName()).isEqualTo(APP);
            assertThat(registered.getScheduleType()).isEqualTo("cron");
            assertThat(registered.getExecutorHandler()).isEqualTo("distCronJob");
            assertThat(registered.getExecutorParam()).isEqualTo("[arg1]");
            // 本地任务（distributed=false）不会写库
            assertThat(jdbcTemplate.queryForObject("SELECT COUNT(*) FROM " + JOB_TABLE, Integer.class)).isEqualTo(1);
            // 两把锁都初始化好
            assertThat(jdbcTemplate.queryForList(
                    "SELECT lock_name FROM " + LOCK_TABLE + " ORDER BY lock_name", String.class))
                    .containsExactly("register_lock", "schedule_lock");
        } finally {
            handler.stop();
        }
    }

    private EasyJobConfig config() {
        EasyJobConfig config = new EasyJobConfig();
        config.setAppName(APP);
        config.setJdbcTemplate(jdbcTemplate);
        config.setJobInfoTableName(JOB_TABLE);
        config.setJobLockTableName(LOCK_TABLE);
        return config;
    }

    private static EasyScheduledConfigurerFactory newFactory(EasyJobConfig config) {
        EasyScheduledConfigurerFactory factory =
                new EasyScheduledConfigurerFactory(config, new SystemEnvironmentConfigurable("com.swak.test"));
        factory.setBeanClassLoader(JobSchedulerIntegrationTest.class.getClassLoader());
        return factory;
    }

    private static EasyJobInfo job(String jobName, long triggerNextTime) {
        return EasyJobInfo.builder()
                .appName(APP)
                .jobName(jobName)
                .scheduleType("cron")
                .scheduleConf("0 0 3 * * ?")
                .executorHandler("testHandler")
                .executorParam("a,b")
                .shardingNum(0)
                .shardingCount(1)
                .scheduleEnabled("")
                .triggerLastTime(0L)
                .triggerNextTime(triggerNextTime)
                .distributed(true)
                .build();
    }

    /** 调度线程启动本身要等 5 秒对齐秒刻度，这里最多等 15 秒。 */
    private void awaitTriggers(int expected) {
        long deadline = System.currentTimeMillis() + 15_000;
        while (System.currentTimeMillis() < deadline) {
            if (executed.get() >= expected) {
                return;
            }
            try {
                Thread.sleep(100);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return;
            }
        }
    }

    @SwakScheduled(jobName = "distCronJob", cron = "0 0 3 * * ?", params = {"arg1"})
    static class DistributedCronJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    private static boolean reachable() {
        try (Connection ignored = DriverManager.getConnection(
                "jdbc:mysql://" + HOST + ":" + PORT + "/?connectTimeout=1500&socketTimeout=1500", USER, PASSWORD)) {
            return true;
        } catch (SQLException e) {
            return false;
        }
    }
}
