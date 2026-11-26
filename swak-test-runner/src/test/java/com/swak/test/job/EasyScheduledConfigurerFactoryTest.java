package com.swak.test.job;

import com.swak.common.dto.Response;
import com.swak.core.environment.SystemEnvironmentConfigurable;
import com.swak.easyjob.EasyJobConfig;
import com.swak.easyjob.EasyJobContext;
import com.swak.easyjob.EasyJobHandler;
import com.swak.easyjob.EasyScheduledConfigurerFactory;
import com.swak.easyjob.annotation.EasyJobInfo;
import com.swak.easyjob.annotation.SwakScheduled;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.Scope;
import org.springframework.beans.factory.support.DefaultListableBeanFactory;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.StandardEnvironment;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.ScheduledTaskRegistrar;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link EasyScheduledConfigurerFactory} 注解解析与任务注册用例。
 * <p>
 * 这里不建库，只用 mock 的 {@link ApplicationContext} 提供带 {@code @SwakScheduled} 的 bean，
 * 把「注解 → EasyJobInfo → 调度注册」这条链路覆盖完整。
 */
@DisplayName("EasyJob 注解解析与注册")
class EasyScheduledConfigurerFactoryTest {

    private EasyJobConfig config;
    private SystemEnvironmentConfigurable systemConfig;
    private JdbcTemplate jdbcTemplate;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        config = new EasyJobConfig();
        config.setAppName("unit-app");
        config.setJdbcTemplate(jdbcTemplate);
        config.setJobInfoTableName("t_unit_job_info");
        config.setJobLockTableName("t_unit_job_lock");
        systemConfig = new SystemEnvironmentConfigurable("com.swak.test");
    }

    private EasyScheduledConfigurerFactory newFactory() {
        EasyScheduledConfigurerFactory factory = new EasyScheduledConfigurerFactory(config, systemConfig);
        factory.setBeanClassLoader(getClass().getClassLoader());
        factory.setBeanFactory(new DefaultListableBeanFactory());
        factory.setEnvironment(new StandardEnvironment());
        return factory;
    }

    private static ApplicationContext contextOf(Map<String, Object> beans) {
        ApplicationContext context = mock(ApplicationContext.class);
        when(context.getBeansWithAnnotation(SwakScheduled.class)).thenReturn(beans);
        return context;
    }

    @Test
    @DisplayName("构造时校验 appName、JdbcTemplate 与两张表名")
    void constructorValidation() {
        assertThatThrownBy(() -> new EasyScheduledConfigurerFactory(null, systemConfig))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("easyJobConfig is required");

        EasyJobConfig noAppName = new EasyJobConfig();
        noAppName.setJdbcTemplate(jdbcTemplate);
        assertThatThrownBy(() -> new EasyScheduledConfigurerFactory(noAppName, systemConfig))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("appName is required");

        EasyJobConfig noJdbc = new EasyJobConfig();
        noJdbc.setAppName("app");
        assertThatThrownBy(() -> new EasyScheduledConfigurerFactory(noJdbc, systemConfig))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JdbcTemplate is required");

        EasyJobConfig noInfoTable = new EasyJobConfig();
        noInfoTable.setAppName("app");
        noInfoTable.setJdbcTemplate(jdbcTemplate);
        noInfoTable.setJobInfoTableName("");
        assertThatThrownBy(() -> new EasyScheduledConfigurerFactory(noInfoTable, systemConfig))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("jobInfoTableName is required");

        EasyJobConfig noLockTable = new EasyJobConfig();
        noLockTable.setAppName("app");
        noLockTable.setJdbcTemplate(jdbcTemplate);
        noLockTable.setJobLockTableName("");
        assertThatThrownBy(() -> new EasyScheduledConfigurerFactory(noLockTable, systemConfig))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("JobLockTableName is required");
    }

    @Test
    @DisplayName("cron 注解按分片数展开，SpEL 表达式先求值再建 CronExpression")
    void registrationWithCronAndSharding() {
        Map<String, Object> beans = new LinkedHashMap<>();
        beans.put("cronJob", new CronShardingJob());
        EasyScheduledConfigurerFactory factory = newFactory();
        factory.setApplicationContext(contextOf(beans));

        List<EasyJobInfo> infos = factory.doRegistration();
        assertThat(infos).hasSize(2);
        assertThat(infos).extracting(EasyJobInfo::getJobName).containsExactly("cronJob0", "cronJob1");
        assertThat(infos).extracting(EasyJobInfo::getShardingNum).containsExactly(0, 1);
        assertThat(infos).extracting(EasyJobInfo::getScheduleType).containsOnly("cron");
        // 注解里写的是 SpEL，注册前会被求值成真正的 cron 表达式
        assertThat(infos).extracting(EasyJobInfo::getScheduleConf)
                .containsExactly("0 0/5 * * * ?", "0 1/5 * * * ?");
        EasyJobInfo first = infos.get(0);
        assertThat(first.getAppName()).isEqualTo("unit-app");
        assertThat(first.getExecutorHandler()).isEqualTo("cronJob");
        assertThat(first.getShardingCount()).isEqualTo(2);
        assertThat(first.getTriggerNextTime()).isGreaterThan(System.currentTimeMillis());
        assertThat(first.isDistributed()).isTrue();
    }

    @Test
    @DisplayName("fixedRate 注解按 unit 折算成秒，并落 appName")
    void registrationWithFixedRate() {
        Map<String, Object> beans = Map.of("rateJob", new FixedRateJob());
        EasyScheduledConfigurerFactory factory = newFactory();
        factory.setApplicationContext(contextOf(beans));

        List<EasyJobInfo> infos = factory.doRegistration();
        assertThat(infos).hasSize(1);
        EasyJobInfo info = infos.get(0);
        assertThat(info.getJobName()).isEqualTo("rateJob0");
        assertThat(info.getScheduleType()).isEqualTo("rate");
        // 10 秒
        assertThat(info.getScheduleConf()).isEqualTo("10");
        assertThat(info.getExecutorParam()).isEqualTo("[p1, p2]");
        assertThat(info.isDistributed()).isFalse();
        // 之前固定频率分支漏了 appName，分布式注册会写空应用名
        assertThat(info.getAppName()).isEqualTo("unit-app");
    }

    @Test
    @DisplayName("分片数与表达式个数不一致时快速失败")
    void shardingCountMismatch() {
        EasyScheduledConfigurerFactory cronFactory = newFactory();
        cronFactory.setApplicationContext(contextOf(Map.of("badCronJob", new BadCronJob())));
        assertThatThrownBy(cronFactory::doRegistration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sharding count illegal");

        EasyScheduledConfigurerFactory rateFactory = newFactory();
        rateFactory.setApplicationContext(contextOf(Map.of("badRateJob", new BadRateJob())));
        assertThatThrownBy(rateFactory::doRegistration)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("sharding count illegal");
    }

    @Test
    @DisplayName("非分布式任务按 cron / fixedRate 分别注册到本地调度器")
    void configureTasks() {
        Map<String, Object> beans = new LinkedHashMap<>();
        beans.put("localCronJob", new LocalCronJob());
        beans.put("localRateJob", new LocalFixedRateJob());
        EasyScheduledConfigurerFactory factory = newFactory();
        factory.setApplicationContext(contextOf(beans));

        ScheduledTaskRegistrar registrar = new ScheduledTaskRegistrar();
        factory.configureTasks(registrar);

        assertThat(registrar.getTriggerTaskList()).hasSize(1);
        assertThat(registrar.getFixedDelayTaskList()).hasSize(1);
        // fixedRate 的 scheduleConf 是秒，注册时必须乘 1000 换成毫秒
        assertThat(registrar.getFixedDelayTaskList().get(0).getIntervalDuration().toMillis()).isEqualTo(15_000L);
    }

    @Test
    @DisplayName("enabled 支持空、布尔、数字与 SpEL，非法类型直接报错")
    void resolveAsBoolean() {
        EasyScheduledConfigurerFactory factory = newFactory();
        assertThat(factory.resolveAsBoolean("")).isTrue();
        assertThat(factory.resolveAsBoolean("false")).isFalse();
        assertThat(factory.resolveAsBoolean("true")).isTrue();
        assertThat(factory.resolveAsBoolean("#{true}")).isTrue();
        // 库里 schedule_enabled 习惯存 1/0
        assertThat(factory.resolveAsBoolean("1")).isTrue();
        assertThat(factory.resolveAsBoolean("0")).isFalse();

        assertThatThrownBy(() -> factory.resolveAsBoolean("#{T(java.util.Collections).emptyList()}"))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("Resolved to [class java.util.Collections$EmptyList]");
    }

    @Test
    @DisplayName("表达式解析失败或结果为空时保留原始字符串")
    void resolveAsString() {
        EasyScheduledConfigurerFactory factory = newFactory();
        assertThat(factory.resolveAsString("")).isEmpty();
        assertThat(factory.resolveAsString("0 0/5 * * * ?")).isEqualTo("0 0/5 * * * ?");
        assertThat(factory.resolveAsString("#{'0/1 * * * * ?'}")).isEqualTo("0/1 * * * * ?");
        assertThat(factory.resolveAsString("#{30}")).isEqualTo("30");
        assertThat(factory.resolveAsString("#{null}")).isEqualTo("#{null}");
    }

    @Test
    @DisplayName("BeanExpressionContext 的 listener scope 是带缓存的单例作用域")
    void listenerJobScope() {
        EasyScheduledConfigurerFactory factory = newFactory();
        Scope scope = (Scope) ReflectionTestUtils.getField(factory, "listenerScope");
        assertThat(scope).isNotNull();

        AtomicInteger created = new AtomicInteger();
        Object first = scope.get("job", () -> {
            created.incrementAndGet();
            return "instance";
        });
        Object again = scope.get("job", () -> {
            created.incrementAndGet();
            return "other";
        });
        assertThat(again).isSameAs(first);
        assertThat(created).hasValue(1);
        assertThat(scope.resolveContextualObject("job")).isEqualTo("instance");
        assertThat(scope.resolveContextualObject("missing")).isNull();
        assertThat(scope.getConversationId()).isNull();
        scope.registerDestructionCallback("job", () -> {
        });

        assertThat(scope.remove("job")).isEqualTo("instance");
        assertThat(scope.remove("job")).isNull();
    }

    @Test
    @DisplayName("锁表初始化：缺数据时写入，已存在时跳过")
    void registerJobLock() {
        EasyScheduledConfigurerFactory factory = newFactory();
        when(jdbcTemplate.queryForObject(anyString(), eq(Integer.class), eq("unit-app"), anyString()))
                .thenReturn(0, 3);
        when(jdbcTemplate.update(anyString(), eq("unit-app"), anyString())).thenReturn(1);

        ReflectionTestUtils.invokeMethod(factory, "registerJobLock");

        // register_lock 缺数据写入一次，schedule_lock 已存在跳过，因此只 update 一次
        verify(jdbcTemplate).update(anyString(), eq("unit-app"), eq("register_lock"));
    }

    @Test
    @DisplayName("取不到连接时注册流程降级为 false，不抛出启动异常")
    void registerByDistributedWithoutConnection() throws SQLException {
        EasyScheduledConfigurerFactory factory = newFactory();
        DataSource broken = mock(DataSource.class);
        when(broken.getConnection()).thenThrow(new SQLException("connection refused"));
        config.setJdbcTemplate(new JdbcTemplate(broken));

        Boolean result = ReflectionTestUtils.invokeMethod(factory, "registerByDistributed");
        assertThat(result).isFalse();
        // 拿不到连接，业务 SQL 一行都没发出去
        verifyNoInteractions(jdbcTemplate);
    }

    @Test
    @DisplayName("cron 表达式非法时包装成启动异常")
    void invalidCronExpression() {
        EasyScheduledConfigurerFactory factory = newFactory();
        factory.setApplicationContext(contextOf(Map.of("parseFailJob", new InvalidCronJob())));
        assertThatThrownBy(factory::doRegistration)
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("job表达解析异常");
    }

    @Test
    @DisplayName("注册提交阶段 SQL 异常被吞掉，连接资源仍会释放")
    void registerByDistributedSwallowsSqlErrorsInFinally() throws SQLException {
        EasyScheduledConfigurerFactory factory = newFactory();
        factory.setApplicationContext(contextOf(Map.of()));

        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        PreparedStatement statement = mock(PreparedStatement.class);
        when(dataSource.getConnection()).thenReturn(connection);
        when(connection.getAutoCommit()).thenReturn(true);
        when(connection.prepareStatement(anyString())).thenReturn(statement);
        // 主流程 setAutoCommit(false) 正常，回收阶段恢复 true 时抛错
        doThrow(new SQLException("commit failed")).when(connection).commit();
        doThrow(new SQLException("restore autocommit failed")).when(connection).setAutoCommit(true);
        doThrow(new SQLException("close failed")).when(connection).close();
        doThrow(new SQLException("statement close failed")).when(statement).close();
        config.setJdbcTemplate(new JdbcTemplate(dataSource));

        Boolean result = ReflectionTestUtils.invokeMethod(factory, "registerByDistributed");
        assertThat(result).isFalse();
        verify(connection).close();
        verify(statement).close();
    }

    // ---------------------------------------------------------------- 夹具

    @SwakScheduled(jobName = "cronJob", cron = {"0 0/5 * * * ?", "0 1/5 * * * ?"}, shardingCount = 2)
    static class CronShardingJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "rateJob", fixedRate = 10, unit = TimeUnit.SECONDS,
            params = {"p1", "p2"}, distributed = false)
    static class FixedRateJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "badCronJob", cron = {"0 0/5 * * * ?"}, shardingCount = 2)
    static class BadCronJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "badRateJob", fixedRate = 5, shardingCount = 2)
    static class BadRateJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "localCronJob", cron = "0/1 * * * * ?", distributed = false)
    static class LocalCronJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "localRateJob", fixedRate = 15, unit = TimeUnit.SECONDS, distributed = false)
    static class LocalFixedRateJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }

    @SwakScheduled(jobName = "parseFailJob", cron = "not-a-cron")
    static class InvalidCronJob implements EasyJobHandler {
        @Override
        public Response<Void> execute(EasyJobContext context) {
            return Response.success();
        }
    }
}
