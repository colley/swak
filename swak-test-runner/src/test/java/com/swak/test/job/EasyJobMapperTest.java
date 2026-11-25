package com.swak.test.job;

import com.swak.easyjob.EasyJobConfig;
import com.swak.easyjob.annotation.EasyJobInfo;
import com.swak.easyjob.mapper.EasyJobMapper;
import com.swak.easyjob.mapper.EasyJobMapperImpl;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link EasyJobMapperImpl} 真库用例：注册、按名字查、调度时间更新与到期任务筛选。
 * <p>
 * 这个 mapper 全部是字符串拼 SQL + 手写 RowMapper，列名对不上时只有真库能发现。
 */
@DisplayName("EasyJob 数据访问")
class EasyJobMapperTest {

    private static final String HOST = System.getProperty("swak.test.mysql.host", "127.0.0.1");
    private static final String PORT = System.getProperty("swak.test.mysql.port", "3306");
    private static final String USER = System.getProperty("swak.test.mysql.user", "root");
    private static final String PASSWORD = System.getProperty("swak.test.mysql.password", "123456");
    private static final String URL = "jdbc:mysql://" + HOST + ":" + PORT
            + "/swak_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&createDatabaseIfNotExist=true";

    private static final String JOB_TABLE = "t_easy_job_info";
    private static final String LOCK_TABLE = "t_easy_job_lock";
    private static final String APP = "swak-test-app";

    private static DriverManagerDataSource dataSource;
    private static JdbcTemplate jdbcTemplate;
    private static EasyJobMapper mapper;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 MySQL 不可用，跳过 EasyJob mapper 用例");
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

        EasyJobConfig config = new EasyJobConfig();
        config.setAppName(APP);
        config.setJdbcTemplate(jdbcTemplate);
        config.setJobInfoTableName(JOB_TABLE);
        config.setJobLockTableName(LOCK_TABLE);
        mapper = new EasyJobMapperImpl(config);
    }

    @AfterAll
    static void tearDown() {
        if (jdbcTemplate != null) {
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + JOB_TABLE);
            jdbcTemplate.execute("DROP TABLE IF EXISTS " + LOCK_TABLE);
        }
    }

    @BeforeEach
    void cleanData() {
        jdbcTemplate.execute("TRUNCATE TABLE " + JOB_TABLE);
        jdbcTemplate.execute("TRUNCATE TABLE " + LOCK_TABLE);
    }

    @Test
    @DisplayName("批量注册写入全部字段，空列表直接返回 false")
    void register() {
        assertThat(mapper.register(Collections.emptyList())).isFalse();

        List<EasyJobInfo> infos = List.of(
                job("job-a", 1_000L, 2_000L),
                job("job-b", 3_000L, 4_000L));
        assertThat(mapper.register(infos)).isTrue();

        EasyJobInfo loaded = mapper.findByJobName("job-a");
        assertThat(loaded).isNotNull();
        assertThat(loaded.getAppName()).isEqualTo(APP);
        assertThat(loaded.getJobName()).isEqualTo("job-a");
        assertThat(loaded.getScheduleType()).isEqualTo("CRON");
        assertThat(loaded.getScheduleConf()).isEqualTo("0 0/5 * * * ?");
        assertThat(loaded.getExecutorHandler()).isEqualTo("handler");
        assertThat(loaded.getExecutorParam()).isEqualTo("param");
        assertThat(loaded.getShardingNum()).isEqualTo(0);
        assertThat(loaded.getShardingCount()).isEqualTo(1);
        assertThat(loaded.getScheduleEnabled()).isEqualTo("1");
        assertThat(loaded.getTriggerLastTime()).isEqualTo(1_000L);
        assertThat(loaded.getTriggerNextTime()).isEqualTo(2_000L);
        assertThat(loaded.getId()).isPositive();

        // REPLACE INTO：同名任务再次注册是覆盖而不是报错
        assertThat(mapper.register(List.of(job("job-a", 5_000L, 6_000L)))).isTrue();
        assertThat(mapper.findByJobName("job-a").getTriggerNextTime()).isEqualTo(6_000L);
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + JOB_TABLE, Integer.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("按条件更新调度时间，到期任务按 next_time 过滤")
    void scheduleUpdateAndQuery() {
        mapper.register(List.of(
                job("job-due", 0L, 1_000L),
                job("job-future", 0L, 9_999L)));

        EasyJobInfo due = mapper.findByJobName("job-due");
        due.setTriggerLastTime(1_000L);
        due.setTriggerNextTime(8_000L);
        assertThat(mapper.scheduleUpdate(due)).isEqualTo(1);
        assertThat(mapper.findByJobName("job-due").getTriggerNextTime()).isEqualTo(8_000L);

        List<EasyJobInfo> upcoming = mapper.scheduleJobQuery(8_000L);
        assertThat(upcoming).extracting(EasyJobInfo::getJobName).containsExactly("job-due");

        assertThat(mapper.scheduleJobQuery(500L)).isEmpty();
        assertThat(mapper.scheduleJobQuery(10_000L)).hasSize(2);
    }

    @Test
    @DisplayName("任务锁数据只会初始化一次")
    void initJobLockData() {
        assertThat(mapper.initJobLockData("lock-a")).isTrue();
        // 第二次走 count>0 分支
        assertThat(mapper.initJobLockData("lock-a")).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + LOCK_TABLE + " WHERE lock_name='lock-a'", Integer.class)).isEqualTo(1);

        // 不同锁名独立
        assertThat(mapper.initJobLockData("lock-b")).isTrue();
        assertThat(jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM " + LOCK_TABLE, Integer.class)).isEqualTo(2);
    }

    @Test
    @DisplayName("查询不到任务时抛 IncorrectResultSize，不会返回 null")
    void findByJobNameMissing() {
        assertThat(mapper.getJdbcTemplate()).isSameAs(jdbcTemplate);
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> mapper.findByJobName("not-exists"))
                .isInstanceOf(org.springframework.dao.EmptyResultDataAccessException.class);
    }

    private static EasyJobInfo job(String jobName, long lastTime, long nextTime) {
        return EasyJobInfo.builder()
                .appName(APP)
                .jobName(jobName)
                .scheduleType("CRON")
                .scheduleConf("0 0/5 * * * ?")
                .executorHandler("handler")
                .executorParam("param")
                .shardingNum(0)
                .shardingCount(1)
                .scheduleEnabled("1")
                .triggerLastTime(lastTime)
                .triggerNextTime(nextTime)
                .build();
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
