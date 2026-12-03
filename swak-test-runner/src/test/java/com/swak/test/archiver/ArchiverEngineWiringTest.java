package com.swak.test.archiver;

import com.swak.archiver.common.SwakTemplateExecutor;
import com.swak.archiver.conf.ArchiverProperties;
import com.swak.archiver.executor.ClickArchiverEngineExecutor;
import com.swak.archiver.executor.MysqlArchiverEngineExecutor;
import com.swak.archiver.spring.configuration.ArchiverAutoConfiguration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.test.util.ReflectionTestUtils;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 归档自动配置：两套引擎各自绑定自己的数据源（曾经 clickhouse 引擎误判 mysql 数据源）。
 */
class ArchiverEngineWiringTest {

    private AnnotationConfigApplicationContext context(ArchiverProperties properties) {
        AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext();
        if (properties != null) {
            context.registerBean("archiverProperties", ArchiverProperties.class, () -> properties);
        }
        context.register(ArchiverAutoConfiguration.class);
        context.refresh();
        return context;
    }

    private static SwakTemplateExecutor executorOf(Object engine) {
        return (SwakTemplateExecutor) ReflectionTestUtils.getField(engine, "executor");
    }

    @Test
    @DisplayName("两套引擎分别绑定 mysql 与 clickhouse 数据源")
    void enginesBindTheirOwnDataSource() {
        DataSource mysqlDataSource = mock(DataSource.class);
        DataSource clickhouseDataSource = mock(DataSource.class);
        ArchiverProperties properties = new ArchiverProperties();
        properties.setMysqlDataSource(mysqlDataSource);
        properties.setClickhouseDataSource(clickhouseDataSource);

        try (AnnotationConfigApplicationContext context = context(properties)) {
            SwakTemplateExecutor mysql = executorOf(context.getBean(MysqlArchiverEngineExecutor.class));
            SwakTemplateExecutor clickhouse = executorOf(context.getBean(ClickArchiverEngineExecutor.class));

            assertThat(mysql.getJdbcTemplate().getDataSource()).isSameAs(mysqlDataSource);
            assertThat(mysql.getTransactionTemplate()).isNotNull();

            assertThat(clickhouse.getJdbcTemplate().getDataSource()).isSameAs(clickhouseDataSource);
            // clickhouse 只做 DDL，不开事务
            assertThat(clickhouse.getTransactionTemplate()).isNull();
        }
    }

    @Test
    @DisplayName("只配置 clickhouse 数据源时，clickhouse 引擎也必须有执行器")
    void clickhouseEngineWorksWithoutMysqlDataSource() {
        DataSource clickhouseDataSource = mock(DataSource.class);
        ArchiverProperties properties = new ArchiverProperties();
        properties.setClickhouseDataSource(clickhouseDataSource);

        try (AnnotationConfigApplicationContext context = context(properties)) {
            assertThat(executorOf(context.getBean(ClickArchiverEngineExecutor.class))).isNotNull();
            assertThat(executorOf(context.getBean(MysqlArchiverEngineExecutor.class))).isNull();
        }
    }

    @Test
    @DisplayName("只配置 mysql 数据源时不做 clickhouse 初始化")
    void mysqlEngineWorksWithoutClickhouseDataSource() {
        DataSource mysqlDataSource = mock(DataSource.class);
        ArchiverProperties properties = new ArchiverProperties();
        properties.setMysqlDataSource(mysqlDataSource);

        try (AnnotationConfigApplicationContext context = context(properties)) {
            assertThat(executorOf(context.getBean(ClickArchiverEngineExecutor.class))).isNull();
            assertThat(executorOf(context.getBean(MysqlArchiverEngineExecutor.class))).isNotNull();
        }
    }

    @Test
    @DisplayName("没有 ArchiverProperties 时不注册任何引擎")
    void noEnginesWithoutProperties() {
        try (AnnotationConfigApplicationContext context = context(null)) {
            assertThat(context.getBeanNamesForType(MysqlArchiverEngineExecutor.class)).isEmpty();
            assertThat(context.getBeanNamesForType(ClickArchiverEngineExecutor.class)).isEmpty();
        }
    }
}
