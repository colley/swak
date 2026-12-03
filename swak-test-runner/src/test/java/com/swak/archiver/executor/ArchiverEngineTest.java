package com.swak.archiver.executor;

import com.swak.archiver.conf.ArchiveConfig;
import com.swak.archiver.conf.ArchiveItem;
import com.swak.archiver.conf.ArchiveLog;
import com.swak.archiver.notify.ArchiveMonitor;
import io.gitee.swak.fixture.archiver.FakeTemplateExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.jdbc.support.rowset.SqlRowSetMetaData;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 归档引擎：责任链装配、监控汇总与失败上报。
 */
class ArchiverEngineTest {

    private JdbcTemplate jdbcTemplate;

    private FakeTemplateExecutor executor;

    private ArchiveConfig config;

    private RecordingMonitor monitor;

    static class RecordingMonitor implements ArchiveMonitor {

        final List<ArchiveLog> logs = new ArrayList<>();

        @Override
        public void monitor(ArchiveLog archiveLog) {
            logs.add(archiveLog);
        }
    }

    private static SqlRowSet rowSet(String... columns) {
        SqlRowSet rowSet = mock(SqlRowSet.class);
        SqlRowSetMetaData metaData = mock(SqlRowSetMetaData.class);
        when(rowSet.getMetaData()).thenReturn(metaData);
        when(metaData.getColumnCount()).thenReturn(columns.length);
        for (int i = 0; i < columns.length; i++) {
            when(metaData.getColumnName(i + 1)).thenReturn(columns[i]);
        }
        return rowSet;
    }

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        executor = new FakeTemplateExecutor(jdbcTemplate);
        monitor = new RecordingMonitor();
        config = new ArchiveConfig();
        config.setLimit(10);
        config.setTxnSize(3);
        config.setSleep(0L);
        config.setSrcTblName("trace_src");
        config.setDesTblName("trace_des");
        config.setDatabaseName("fdc_dev");
        config.setRecipients("a@x.com,b@x.com");
    }

    @Test
    @DisplayName("mysql 引擎：表结构校验→count→maxId→批次归档 全链路跑通并汇总监控")
    void mysqlEngineRunsWholeChain() {
        executor.rowSetQueue.addAll(java.util.Arrays.asList(rowSet("id", "name"), rowSet("id", "name")));
        executor.totalCount = 5;
        executor.maxId = 100L;
        executor.updateRows = 0;

        new MysqlArchiverEngineExecutor(executor, monitor).engine(config);

        assertThat(monitor.logs).hasSize(1);
        ArchiveLog log = monitor.logs.get(0);
        assertThat(log.isSucc()).isTrue();
        assertThat(log.getMaxId()).isEqualTo(100L);
        assertThat(log.getDataCount()).isEqualTo(5);
        assertThat(log.getRemainCount()).isEqualTo(5);
        assertThat(log.getRecipients()).containsExactlyInAnyOrder("a@x.com", "b@x.com");
        assertThat(log.getCostTime()).isNotNull();
        assertThat(executor.updatedSql).singleElement().asString().startsWith("replace INTO trace_des");
    }

    @Test
    @DisplayName("mysql 引擎：执行器缺失时初始化失败，监控收到失败汇总而不是抛异常")
    void engineReportsFailureWithoutExecutor() {
        assertThatCode(() -> new MysqlArchiverEngineExecutor(null, monitor).engine(config))
                .doesNotThrowAnyException();

        assertThat(monitor.logs).hasSize(1);
        assertThat(monitor.logs.get(0).isSucc()).isFalse();
        assertThat(monitor.logs.get(0).getTraceInfo()).contains("SwakTemplateExecutor");
    }

    @Test
    @DisplayName("clickhouse 引擎：按分区删除，链路无 count/maxId")
    @SuppressWarnings("unchecked")
    void clickhouseEngineDropsPartitions() {
        config.setArchive(false);
        config.setClickhouseDb(true);
        config.setClusterName("fdc_cluster");
        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenReturn(Collections.singletonList("20230101"));

        new ClickArchiverEngineExecutor(executor, monitor).engine(config);

        verify(jdbcTemplate).execute(
                "alter table fdc_dev.trace_src ON CLUSTER fdc_cluster drop partition '20230101'");
        assertThat(monitor.logs).hasSize(1);
        assertThat(monitor.logs.get(0).isSucc()).isTrue();
    }

    @Test
    @DisplayName("没有配置监控时回落到日志监控，不抛异常")
    void engineFallsBackToLogMonitor() {
        executor.totalCount = 0;

        assertThatCode(() -> new ClickArchiverEngineExecutor(executor, null).engine(config))
                .doesNotThrowAnyException();
    }

    @Test
    @DisplayName("done：删除流程按删除数计算剩余量，负数归零")
    void doneUsesDeletedCountForDeleteFlow() {
        config.setArchive(false);
        ArchiveItem item = new ArchiveItem(config);
        item.setExecutor(executor);
        item.setDataCount(10);
        item.getDelNum().set(4);

        new MysqlArchiverEngineExecutor(executor, monitor).done(item, null);
        assertThat(monitor.logs.get(0).getRemainCount()).isEqualTo(6);

        item.getDelNum().set(20);
        new MysqlArchiverEngineExecutor(executor, monitor).done(item, null);
        assertThat(monitor.logs.get(1).getRemainCount()).isZero();
    }

    @Test
    @DisplayName("done：异常时带上异常信息")
    void doneCarriesExceptionMessage() {
        ArchiveItem item = new ArchiveItem(config);
        item.setExecutor(executor);

        new MysqlArchiverEngineExecutor(executor, monitor).done(item, new IllegalStateException("boom"));

        assertThat(monitor.logs.get(0).isSucc()).isFalse();
        assertThat(monitor.logs.get(0).getTraceInfo()).isEqualTo("boom");
        assertThat(monitor.logs.get(0).isSendEmail()).isFalse();
    }

    @Test
    @DisplayName("cancel 是空实现，责任链装配固定")
    void cancelAndHandlerChain() {
        MysqlArchiverEngineExecutor mysql = new MysqlArchiverEngineExecutor(executor, monitor);
        ClickArchiverEngineExecutor click = new ClickArchiverEngineExecutor(executor, monitor);

        assertThatCode(mysql::cancel).doesNotThrowAnyException();
        assertThat(mysql.getArchiveHandler()).hasSize(5);
        assertThat(click.getArchiveHandler()).hasSize(3);
    }
}
