package com.swak.test.autoconfigure;

import com.swak.core.environment.SystemEnvironmentConfigurable;
import com.swak.easyjob.EasyJobConfig;
import com.swak.easyjob.EasyScheduledConfigurerFactory;
import com.swak.easyjob.JobScheduleHandler;
import com.swak.easyjob.spring.configuration.EasyJobAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * Job 自动配置：以业务方声明的 {@link EasyJobConfig} 为开关，并负责补全 appName。
 */
@DisplayName("EasyJob 自动配置")
class EasyJobAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(EasyJobAutoConfiguration.class));

    @Test
    @DisplayName("未声明 EasyJobConfig 时不装配调度器")
    void withoutConfigBean() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean(EasyScheduledConfigurerFactory.class);
        });
    }

    @Test
    @DisplayName("appName 缺省时取 spring.application.name")
    void fillsAppNameFromSystemConfig() {
        EasyJobConfig config = new EasyJobConfig();
        config.setJdbcTemplate(mockJdbcTemplate());
        SystemEnvironmentConfigurable systemConfig = mock(SystemEnvironmentConfigurable.class);
        when(systemConfig.getAppName()).thenReturn("sys-app");

        runner.withBean(EasyJobConfig.class, () -> config)
                .withBean(SystemEnvironmentConfigurable.class, () -> systemConfig)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(config.getAppName()).isEqualTo("sys-app");
                    assertThat(context).hasSingleBean(EasyScheduledConfigurerFactory.class);
                    stopScheduler(context);
                });
    }

    @Test
    @DisplayName("本地环境自动追加环境后缀，避免连本地库时抢线上任务")
    void appendsEnvSuffixOnLocal() {
        EasyJobConfig config = new EasyJobConfig();
        config.setAppName("cfg-app");
        config.setJdbcTemplate(mockJdbcTemplate());
        SystemEnvironmentConfigurable systemConfig = mock(SystemEnvironmentConfigurable.class);
        when(systemConfig.isLocal()).thenReturn(true);
        when(systemConfig.getCurrentEnv()).thenReturn("local");

        runner.withBean(EasyJobConfig.class, () -> config)
                .withBean(SystemEnvironmentConfigurable.class, () -> systemConfig)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(config.getAppName()).isEqualTo("cfg-app_local");
                    stopScheduler(context);
                });
    }

    private static void stopScheduler(AssertableApplicationContext context) {
        EasyScheduledConfigurerFactory factory = context.getBean(EasyScheduledConfigurerFactory.class);
        JobScheduleHandler handler = (JobScheduleHandler) ReflectionTestUtils.getField(factory, "jobScheduleHandler");
        if (handler != null) {
            // 上下文里没有真实库，调度线程只会空转，用例结束前必须停掉
            handler.stop();
        }
    }

    /** 上下文启动时 afterSingletonsInstantiated 会取连接，用 mock 拼一条能走完的链路。 */
    private static JdbcTemplate mockJdbcTemplate() {
        JdbcTemplate jdbcTemplate = mock(JdbcTemplate.class);
        DataSource dataSource = mock(DataSource.class);
        Connection connection = mock(Connection.class);
        try {
            when(dataSource.getConnection()).thenReturn(connection);
            when(connection.getAutoCommit()).thenReturn(true);
            when(connection.prepareStatement(anyString())).thenReturn(mock(PreparedStatement.class));
        } catch (SQLException e) {
            throw new IllegalStateException(e);
        }
        when(jdbcTemplate.getDataSource()).thenReturn(dataSource);
        return jdbcTemplate;
    }
}
