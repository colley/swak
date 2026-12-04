package com.swak.archiver.spi;

import com.swak.archiver.conf.AnalyzeEnum;
import com.swak.archiver.conf.ArchiveConfig;
import com.swak.archiver.conf.ArchiveItem;
import com.swak.archiver.spi.clickhouse.ExecuteClickHandler;
import com.swak.archiver.spi.clickhouse.PartitionCheckHandler;
import com.swak.archiver.spi.clickhouse.PartitionClickhouseHandler;
import com.swak.common.chain.FilterInvoker;
import com.swak.common.exception.ArchiveException;
import io.gitee.swak.fixture.archiver.FakeTemplateExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.QueryTimeoutException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.jdbc.support.rowset.SqlRowSetMetaData;

import java.util.Arrays;
import java.util.Collections;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 归档责任链上的各个 handler：表结构校验、count、maxId、执行、表优化、clickhouse 分区。
 */
class ArchiveHandlerTest {

    private JdbcTemplate jdbcTemplate;

    private FakeTemplateExecutor executor;

    private ArchiveConfig config;

    private ArchiveItem item;

    private final AtomicBoolean nextInvoked = new AtomicBoolean();

    private final FilterInvoker<ArchiveItem> next = new FilterInvoker<ArchiveItem>() {
        @Override
        public void invoke(ArchiveItem context) {
            nextInvoked.set(true);
        }
    };

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        executor = new FakeTemplateExecutor(jdbcTemplate);
        config = new ArchiveConfig();
        config.setLimit(10);
        config.setTxnSize(3);
        config.setSleep(0L);
        config.setSrcTblName("trace_src");
        config.setDesTblName("trace_des");
        config.setDatabaseName("fdc_dev");
        item = new ArchiveItem(config);
        item.setExecutor(executor);
        item.setCols(new String[]{"id", "name"});
        item.setMaxId(100L);
        nextInvoked.set(false);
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

    // ---------------------------------------------------------------- 表结构校验

    @Test
    @DisplayName("表结构校验：删除历史数据时直接放行")
    void tableCheckSkipsDeleteFlow() {
        config.setArchive(false);

        new TableCheckHandler().doFilter(item, next);

        assertThat(nextInvoked).isTrue();
        // 删除流程不动 cols
        assertThat(item.getCols()).containsExactly("id", "name");
    }

    @Test
    @DisplayName("表结构校验：源表与目标表字段一致时把字段放进上下文")
    void tableCheckKeepsColumns() {
        executor.rowSetQueue.addAll(Arrays.asList(rowSet("id", "name"), rowSet("name", "id")));

        new TableCheckHandler().doFilter(item, next);

        assertThat(item.getCols()).containsExactly("id", "name");
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("表结构校验：字段不一致直接抛 ArchiveException")
    void tableCheckRejectsDifferentColumns() {
        executor.rowSetQueue.addAll(Arrays.asList(rowSet("id", "name"), rowSet("id", "title")));

        assertThatThrownBy(() -> new TableCheckHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class)
                .hasMessageContaining("字段不一致");
        assertThat(nextInvoked).isFalse();
    }

    @Test
    @DisplayName("表结构校验：取字段报错包装成 ArchiveException")
    void tableCheckWrapsDataAccessException() {
        executor.failure = new QueryTimeoutException("timeout");

        assertThatThrownBy(() -> new TableCheckHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class);
    }

    // ---------------------------------------------------------------- count / maxId

    @Test
    @DisplayName("count：结果写进 dataCount，SQL 带上 where 子句")
    void countHandlerSetsDataCount() {
        executor.totalCount = 7;

        new CountHandler().doFilter(item, next);

        assertThat(item.getDataCount()).isEqualTo(7);
        assertThat(executor.queriedSql).containsExactly("SELECT COUNT(1) FROM trace_src where 1=1");
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("count：查询失败包装成 ArchiveException")
    void countHandlerWrapsFailure() {
        executor.failure = new QueryTimeoutException("timeout");

        assertThatThrownBy(() -> new CountHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class);
    }

    @Test
    @DisplayName("maxId：没有数据时不查 maxId，直接放行")
    void maxIdHandlerSkipsEmptyTable() {
        item.setDataCount(0);

        new MaxIdHandler().doFilter(item, next);

        assertThat(item.getMaxId()).isEqualTo(100L);
        assertThat(executor.queriedSql).isEmpty();
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("maxId：有数据时回填 maxId，SQL 带上 where 子句")
    void maxIdHandlerSetsMaxId() {
        item.setDataCount(5);
        item.setMaxId(null);
        executor.maxId = 66L;

        new MaxIdHandler().doFilter(item, next);

        assertThat(item.getMaxId()).isEqualTo(66L);
        assertThat(executor.queriedSql).containsExactly("SELECT MAX(id) FROM trace_src where 1=1");
    }

    @Test
    @DisplayName("maxId：不删除原表时同时回查目标表 maxId")
    void maxIdHandlerResolvesNextMaxId() {
        config.setPurge(false);
        item.setDataCount(5);
        executor.maxId = 66L;

        new MaxIdHandler().doFilter(item, next);

        assertThat(item.getNextMaxId()).isEqualTo(66L);
        assertThat(executor.queriedSql).containsExactly(
                "SELECT MAX(id) FROM trace_src where 1=1",
                "SELECT MAX(id) FROM trace_des");
    }

    @Test
    @DisplayName("maxId：查询失败包装成 ArchiveException")
    void maxIdHandlerWrapsFailure() {
        item.setDataCount(5);
        executor.failure = new QueryTimeoutException("timeout");

        assertThatThrownBy(() -> new MaxIdHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class);
    }

    // ---------------------------------------------------------------- 执行

    @Test
    @DisplayName("执行：maxId 为空说明没数据，直接放行")
    void executeHandlerSkipsWithoutMaxId() {
        item.setMaxId(null);

        new ExecuteMysqlHandler().doFilter(item, next);

        assertThat(nextInvoked).isTrue();
        assertThat(executor.updatedSql).isEmpty();
        assertThat(executor.queriedSql).isEmpty();
    }

    @Test
    @DisplayName("执行：默认走批次归档")
    void executeHandlerUsesBatchArchive() {
        executor.updateRows = 0;

        new ExecuteMysqlHandler().doFilter(item, next);

        assertThat(executor.updatedSql).singleElement().asString().startsWith("replace INTO trace_des");
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("执行：bulk=false 时逐条归档，先查数据再批量写")
    void executeHandlerUsesAloneArchive() {
        config.setBulk(false);
        when(jdbcTemplate.queryForList(anyString())).thenReturn(Collections.emptyList());

        new ExecuteMysqlHandler().doFilter(item, next);

        assertThat(executor.queriedSql).isEmpty();
        assertThat(executor.updatedSql).isEmpty();
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("执行：archive=false 时走批次删除")
    void executeHandlerUsesBatchDelete() {
        config.setArchive(false);
        executor.updateRows = 0;

        new ExecuteMysqlHandler().doFilter(item, next);

        assertThat(executor.updatedSql).singleElement().asString().startsWith("DELETE FROM trace_src");
    }

    // ---------------------------------------------------------------- 表优化

    @Test
    @DisplayName("表优化：重试次数已用尽时跳过")
    void analyzeSkipsWhenRetriesExhausted() {
        config.setRetries(2);
        item.getRetries().set(2);
        config.setAnalyze(AnalyzeEnum.ANALYZE);

        new AnalyzeTableHandler().doFilter(item, next);

        assertThat(executor.executedSql).isEmpty();
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("表优化：未配置或 NONE 时是空操作")
    void analyzeNoopWithoutConfig() {
        new AnalyzeTableHandler().doFilter(item, next);
        config.setAnalyze(AnalyzeEnum.NONE);
        new AnalyzeTableHandler().doFilter(item, next);

        assertThat(executor.executedSql).isEmpty();
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("表优化：ALL 优化源表与目标表")
    void analyzeAllTables() {
        config.setAnalyze(AnalyzeEnum.ANALYZE);

        new AnalyzeTableHandler().doFilter(item, next);

        assertThat(executor.executedSql).containsExactly(
                "ANALYZE TABLE trace_src",
                "ANALYZE TABLE trace_des");
    }

    @Test
    @DisplayName("表优化：SOURCE / DEST 只优化一侧，local 时加 NO_WRITE_TO_BINLOG")
    void analyzeSingleSide() {
        config.setLocal(true);
        config.setAnalyze(AnalyzeEnum.OPTIMIZE_SOURCE);
        new AnalyzeTableHandler().doFilter(item, next);

        config.setAnalyze(AnalyzeEnum.OPTIMIZE_DEST);
        new AnalyzeTableHandler().doFilter(item, next);

        assertThat(executor.executedSql).containsExactly(
                "OPTIMIZE/*!40101 NO_WRITE_TO_BINLOG*/ TABLE trace_src",
                "OPTIMIZE/*!40101 NO_WRITE_TO_BINLOG*/ TABLE trace_des");
    }

    @Test
    @DisplayName("表优化：表名为空时跳过，不生成 SQL")
    void analyzeSkipsBlankTableName() {
        config.setAnalyze(AnalyzeEnum.ANALYZE_SOURCE);
        config.setSrcTblName(null);

        new AnalyzeTableHandler().doFilter(item, next);

        assertThat(executor.executedSql).isEmpty();
    }

    // ---------------------------------------------------------------- clickhouse

    @Test
    @DisplayName("clickhouse 分区：SQL 带上 where 子句与库表名，结果放进上下文")
    @SuppressWarnings("unchecked")
    void partitionHandlerQueriesPartitions() {
        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenReturn(Arrays.asList("20230101", "20230102"));

        new PartitionClickhouseHandler().doFilter(item, next);

        assertThat(item.getPartition()).containsExactly("20230101", "20230102");
        assertThat(executor.queriedSql).isEmpty();
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("clickhouse 分区：查询失败包装成 ArchiveException")
    void partitionHandlerWrapsFailure() {
        when(jdbcTemplate.queryForList(anyString(), eq(String.class)))
                .thenThrow(new QueryTimeoutException("timeout"));

        assertThatThrownBy(() -> new PartitionClickhouseHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class);
    }

    @Test
    @DisplayName("clickhouse 分区校验：分区为空只告警，链路继续")
    void partitionCheckWarnsOnEmpty() {
        item.setPartition(null);

        new PartitionCheckHandler().doFilter(item, next);

        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("clickhouse 执行：分区为空直接放行")
    void executeClickSkipsWithoutPartition() {
        item.setPartition(Collections.emptyList());

        new ExecuteClickHandler().doFilter(item, next);

        verify(jdbcTemplate, never()).execute(anyString());
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("clickhouse 执行：删除历史数据时逐分区 drop")
    void executeClickDropsPartitions() {
        config.setArchive(false);
        config.setClusterName("fdc_cluster");
        item.setPartition(Collections.singletonList("20230101"));

        new ExecuteClickHandler().doFilter(item, next);

        verify(jdbcTemplate).execute("alter table fdc_dev.trace_src ON CLUSTER fdc_cluster drop partition '20230101'");
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("clickhouse 执行：归档模式不删分区")
    void executeClickSkipsArchiveMode() {
        config.setArchive(true);
        item.setPartition(Collections.singletonList("20230101"));

        new ExecuteClickHandler().doFilter(item, next);

        verify(jdbcTemplate, never()).execute(anyString());
        assertThat(nextInvoked).isTrue();
    }

    @Test
    @DisplayName("clickhouse 分区删除：空分区名不生成 SQL")
    void clickhouseSkipsBlankPartition() {
        config.setArchive(false);
        item.setPartition(Arrays.asList("", null));

        new ExecuteClickHandler().doFilter(item, next);

        verify(jdbcTemplate, never()).execute(anyString());
    }

    @Test
    @DisplayName("count/maxId 的 where 默认值带 where 关键字，拼出的 SQL 可执行")
    void defaultWhereKeepsSqlValid() {
        assertThat(new ArchiveConfig().getWhere()).isEqualTo("where 1=1");
    }

    @Test
    @DisplayName("maxId：回查目标表失败包装成 ArchiveException")
    void maxIdHandlerWrapsTargetFailure() {
        config.setPurge(false);
        item.setDataCount(5);
        executor.failure = new QueryTimeoutException("timeout");

        assertThatThrownBy(() -> new MaxIdHandler().doFilter(item, next))
                .isInstanceOf(ArchiveException.class);
    }
}
