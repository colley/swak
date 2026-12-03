package com.swak.archiver.executor.impl;

import com.swak.archiver.conf.ArchiveConfig;
import com.swak.archiver.conf.ArchiveItem;
import com.swak.common.exception.ArchiveException;
import io.gitee.swak.fixture.archiver.FakeTemplateExecutor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.TransactionStatus;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 归档执行器：批次归档/批次删除/逐条归档（含分页事务）/clickhouse 分区删除。
 */
class ArchiveExecutorTest {

    private JdbcTemplate jdbcTemplate;

    private FakeTemplateExecutor executor;

    private ArchiveConfig config;

    private ArchiveItem item;

    @BeforeEach
    void setUp() {
        jdbcTemplate = mock(JdbcTemplate.class);
        executor = new FakeTemplateExecutor(jdbcTemplate);
        config = new ArchiveConfig();
        config.setLimit(10);
        config.setTxnSize(3);
        config.setProgressSize(100);
        config.setSleep(0L);
        config.setSrcTblName("trace_src");
        config.setDesTblName("trace_des");
        item = new ArchiveItem(config);
        item.setExecutor(executor);
        item.setCols(new String[]{"id", "name"});
        item.setMaxId(100L);
    }

    private static List<Map<String, Object>> rows(int count) {
        List<Map<String, Object>> rows = new ArrayList<>();
        for (int i = 1; i <= count; i++) {
            Map<String, Object> row = new HashMap<>();
            row.put("id", (long) i);
            row.put("name", "n" + i);
            rows.add(row);
        }
        return rows;
    }

    // ---------------------------------------------------------------- 批次归档

    @Test
    @DisplayName("批次归档：归档并删除，进度按行数累加，没有数据时结束")
    void batchArchiveRunsUntilNoRows() {
        executor.updateRowsQueue.addAll(Arrays.asList(2, 2, 0));

        new BatchArchiveExecutor().execute(item);

        assertThat(item.getProgress().get()).isEqualTo(2);
        assertThat(item.getDelNum().get()).isEqualTo(2);
        assertThat(item.getRepeatNum().get()).isZero();
        assertThat(executor.updatedSql).hasSize(3);
        assertThat(executor.updatedSql.get(0))
                .isEqualTo("replace INTO trace_des(id,name) SELECT !40001 SQL_NO_CACHE id,name FROM trace_src"
                        + " FORCE INDEX(`PRIMARY`) WHERE id<=100 order by id LIMIT 10");
        assertThat(executor.updatedSql.get(1))
                .isEqualTo("DELETE FROM trace_src WHERE id<=100 order by id LIMIT 10");
    }

    @Test
    @DisplayName("批次归档：不删除原表时归档后回查目标表 maxId")
    void batchArchiveWithoutPurgeResolvesNextMaxId() {
        config.setPurge(false);
        executor.updateRowsQueue.addAll(Arrays.asList(2, 0));
        executor.maxId = 88L;

        new BatchArchiveExecutor().execute(item);

        assertThat(item.getNextMaxId()).isEqualTo(88L);
        assertThat(executor.queriedSql).anyMatch(sql -> sql.equals("SELECT MAX(id) FROM trace_des"));
        assertThat(executor.updatedSql).noneMatch(sql -> sql.startsWith("DELETE"));
    }

    @Test
    @DisplayName("批次归档：失败后按重试次数放弃，并回滚事务")
    void batchArchiveGivesUpAfterRetries() {
        config.setRetries(1);
        executor.failure = new IllegalStateException("boom");

        new BatchArchiveExecutor().execute(item);

        assertThat(item.getRetries().get()).isEqualTo(1);
        assertThat(executor.txManager().rollbacked).isEqualTo(1);
        assertThat(item.getProgress().get()).isZero();
    }

    // ---------------------------------------------------------------- 批次删除

    @Test
    @DisplayName("批次删除：逐批删除直到没有可删数据")
    void batchDeleteRunsUntilNoRows() {
        config.setArchive(false);
        executor.updateRowsQueue.addAll(Arrays.asList(3, 0));

        new BatchDeleteExecutor().execute(item);

        assertThat(item.getDelNum().get()).isEqualTo(3);
        assertThat(item.getProgress().get()).isEqualTo(3);
        assertThat(executor.updatedSql).hasSize(2);
        assertThat(executor.updatedSql.get(0))
                .isEqualTo("DELETE FROM trace_src WHERE id<=100 order by id LIMIT 10");
    }

    @Test
    @DisplayName("批次删除：失败后按重试次数放弃")
    void batchDeleteGivesUpAfterRetries() {
        config.setArchive(false);
        config.setRetries(1);
        executor.failure = new IllegalStateException("boom");

        new BatchDeleteExecutor().execute(item);

        assertThat(item.getRetries().get()).isEqualTo(1);
        assertThat(executor.txManager().rollbacked).isEqualTo(1);
    }

    @Test
    @DisplayName("批次删除：archiveItem 是空实现")
    void batchDeleteNeverArchives() {
        assertThat(new BatchDeleteExecutor().archiveItem(item, rows(2))).isZero();
    }

    // ---------------------------------------------------------------- 逐条归档

    @Test
    @DisplayName("逐条归档：按 txnSize 分页，每页一个事务")
    @SuppressWarnings("unchecked")
    void aloneArchivesByPage() {
        when(jdbcTemplate.queryForList(anyString()))
                .thenReturn(rows(3))
                .thenReturn(Collections.emptyList());
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenReturn(new int[]{1, 1, 1});

        new AloneArchiveExecutor().execute(item);

        ArgumentCaptor<String> querySql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, times(2)).queryForList(querySql.capture());
        assertThat(querySql.getAllValues().get(0))
                .isEqualTo("SELECT id,name FROM trace_src FORCE INDEX(`PRIMARY`) WHERE id<=100"
                        + " order by id LIMIT 10");

        @SuppressWarnings("rawtypes")
        ArgumentCaptor<List> batchSql = ArgumentCaptor.forClass(List.class);
        verify(jdbcTemplate, times(2)).batchUpdate(anyString(), batchSql.capture());

        assertThat(item.getProgress().get()).isEqualTo(3);
        assertThat(item.getDelNum().get()).isEqualTo(3);
    }

    @Test
    @DisplayName("逐条归档：查不到数据直接结束")
    void aloneStopsWithoutData() {
        when(jdbcTemplate.queryForList(anyString())).thenReturn(Collections.emptyList());

        new AloneArchiveExecutor().execute(item);

        assertThat(executor.txManager().committed).isZero();
        assertThat(item.getProgress().get()).isZero();
    }

    @Test
    @DisplayName("逐条归档：插入行数为 0 时结束")
    void aloneStopsWhenNoRowInserted() {
        when(jdbcTemplate.queryForList(anyString())).thenReturn(rows(2));
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenReturn(new int[0]);

        new AloneArchiveExecutor().execute(item);

        assertThat(item.getProgress().get()).isZero();
        assertThat(item.getRetries().get()).isZero();
    }

    @Test
    @DisplayName("逐条归档：不删除原表时用 nextMaxId 过滤并回查目标表")
    void aloneWithoutPurgeUsesNextMaxId() {
        config.setPurge(false);
        item.setNextMaxId(0L);
        executor.maxId = 42L;
        when(jdbcTemplate.queryForList(anyString()))
                .thenReturn(rows(1))
                .thenReturn(Collections.emptyList());
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenReturn(new int[]{1});

        new AloneArchiveExecutor().execute(item);

        ArgumentCaptor<String> querySql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, times(2)).queryForList(querySql.capture());
        assertThat(querySql.getAllValues().get(0)).contains("and id>0");
        assertThat(item.getNextMaxId()).isEqualTo(42L);
    }

    @Test
    @DisplayName("逐条归档：超过重试次数后停止，异常不外抛")
    void aloneGivesUpAfterRetries() {
        config.setRetries(1);
        when(jdbcTemplate.queryForList(anyString())).thenThrow(new IllegalStateException("boom"));

        assertThatCode(() -> new AloneArchiveExecutor().execute(item)).doesNotThrowAnyException();
        assertThat(item.getRetries().get()).isEqualTo(1);
    }

    @Test
    @DisplayName("逐条归档：queryItems 在删除原表时不拼 nextMaxId 过滤条件")
    void queryItemsWithoutNextMaxIdFilter() {
        when(jdbcTemplate.queryForList(anyString())).thenReturn(rows(1));

        assertThat(new AloneArchiveExecutor().queryItems(item)).hasSize(1);

        ArgumentCaptor<String> querySql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate).queryForList(querySql.capture());
        assertThat(querySql.getValue()).doesNotContain("and id>");
    }

    @Test
    @DisplayName("逐条归档：空数据不插入、不删除")
    void aloneSkipsEmptyBatches() {
        AloneArchiveExecutor alone = new AloneArchiveExecutor();

        assertThat(alone.archiveItem(item, Collections.emptyList())).isZero();
        assertThat(alone.deleteItem(item, Collections.emptyList())).isZero();
        assertThat(alone.deleteItem(item, Collections.singletonList(new HashMap<>()))).isZero();
    }

    @Test
    @DisplayName("目标表 maxId 查询失败抛 ArchiveException")
    void handlerNextMaxIdFailureThrows() {
        executor.failure = new IllegalStateException("boom");

        assertThatThrownBy(() -> new BatchArchiveExecutor().handlerNextMaxId(item))
                .isInstanceOf(ArchiveException.class);
    }

    @Test
    @DisplayName("提交日志：成功与失败两种分支都能正常拼接")
    void commitLogsRenderBothBranches() {
        BatchArchiveExecutor executorBean = new BatchArchiveExecutor();

        assertThatCode(() -> {
            executorBean.commitArchiveLog(item, 3, 2, true);
            executorBean.commitArchiveLog(item, 3, 2, false);
            executorBean.commitDelLog(item, 2, true);
            executorBean.commitDelLog(item, 2, false);
        }).doesNotThrowAnyException();
    }

    // ---------------------------------------------------------------- 事务回调

    @Test
    @DisplayName("事务回调：archive=false 时走删除分支")
    void callbackRunsDeleteBranch() {
        config.setArchive(false);
        AbsArchiveExecutor.SwakTransactionCallback callback =
                new BatchDeleteExecutor().new SwakTransactionCallback(item, null);
        executor.updateRows = 4;

        assertThat(callback.doInTransaction(mock(TransactionStatus.class))).isEqualTo(4);
        assertThat(item.getDelNum().get()).isEqualTo(4);
    }

    @Test
    @DisplayName("事务回调：归档失败时标记回滚并抛出")
    void callbackMarksRollbackOnFailure() {
        AbsArchiveExecutor.SwakTransactionCallback callback =
                new BatchArchiveExecutor().new SwakTransactionCallback(item, null);
        executor.failure = new IllegalStateException("boom");
        TransactionStatus status = mock(TransactionStatus.class);

        assertThatThrownBy(() -> callback.doInTransaction(status))
                .isInstanceOf(RuntimeException.class)
                .hasMessageContaining("批次归档失败");
        verify(status).setRollbackOnly();
    }

    @Test
    @DisplayName("事务回调：删除失败时标记回滚并抛出")
    void callbackMarksRollbackOnDeleteFailure() {
        config.setArchive(false);
        AbsArchiveExecutor.SwakTransactionCallback callback =
                new BatchDeleteExecutor().new SwakTransactionCallback(item, null);
        executor.failure = new IllegalStateException("boom");
        TransactionStatus status = mock(TransactionStatus.class);

        assertThatThrownBy(() -> callback.doInTransaction(status)).isInstanceOf(RuntimeException.class);
        verify(status).setRollbackOnly();
    }

    // ---------------------------------------------------------------- clickhouse

    @Test
    @DisplayName("clickhouse：按分区逐个 drop，空分区名跳过")
    void clickhouseDropsPartitions() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();
        config.setClickhouseDb(true);
        config.setDatabaseName("fdc_dev");
        config.setClusterName("fdc_cluster");
        item.setPartition(Arrays.asList("20230101", "", "20230102"));

        click.execute(item);

        ArgumentCaptor<String> sql = ArgumentCaptor.forClass(String.class);
        verify(jdbcTemplate, times(2)).execute(sql.capture());
        assertThat(sql.getAllValues())
                .containsExactly(
                        "alter table fdc_dev.trace_src ON CLUSTER fdc_cluster drop partition '20230101'",
                        "alter table fdc_dev.trace_src ON CLUSTER fdc_cluster drop partition '20230102'");
    }

    @Test
    @DisplayName("clickhouse：没配集群时不带 ON CLUSTER")
    void clickhouseWithoutCluster() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();
        config.setDatabaseName("fdc_dev");
        item.setPartition(Collections.singletonList("20230101"));

        click.execute(item);

        verify(jdbcTemplate).execute("alter table fdc_dev.trace_src drop partition '20230101'");
    }

    @Test
    @DisplayName("clickhouse：删除分区失败会重试到上限，异常不外抛")
    void clickhouseRetriesUntilLimit() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();
        config.setDatabaseName("fdc_dev");
        config.setRetries(1);
        item.setPartition(Arrays.asList("20230101", "20230102"));
        doThrow(new IllegalStateException("boom")).when(jdbcTemplate).execute(anyString());

        click.execute(item);

        // 每个分区失败一次后达到重试上限，两个分区累计 2 次
        assertThat(item.getRetries().get()).isEqualTo(2);
        verify(jdbcTemplate, times(2)).execute(anyString());
    }

    @Test
    @DisplayName("clickhouse：归档与删除接口是空实现")
    void clickhouseArchiveAndDeleteAreNoop() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();

        assertThat(click.archiveItem(item, rows(1))).isZero();
        assertThat(click.deleteItem(item, rows(1))).isZero();
    }

    // ---------------------------------------------------------------- 休眠异常

    @Test
    @DisplayName("批次归档：休眠配置为空时只记日志，归档继续")
    void batchArchiveSurvivesBadSleep() {
        config.setSleep(null);
        executor.updateRowsQueue.addAll(Arrays.asList(1, 1, 0));

        new BatchArchiveExecutor().execute(item);

        assertThat(item.getProgress().get()).isEqualTo(1);
        assertThat(item.getRetries().get()).isZero();
    }

    @Test
    @DisplayName("批次删除：休眠配置为空时只记日志，删除继续")
    void batchDeleteSurvivesBadSleep() {
        config.setArchive(false);
        config.setSleep(null);
        executor.updateRowsQueue.addAll(Arrays.asList(1, 0));

        new BatchDeleteExecutor().execute(item);

        assertThat(item.getDelNum().get()).isEqualTo(1);
    }

    @Test
    @DisplayName("逐条归档：休眠配置为空时只记日志，循环继续")
    void aloneSurvivesBadSleep() {
        config.setSleep(null);
        when(jdbcTemplate.queryForList(anyString()))
                .thenReturn(rows(1))
                .thenReturn(Collections.emptyList());
        when(jdbcTemplate.batchUpdate(anyString(), anyList())).thenReturn(new int[]{1});

        new AloneArchiveExecutor().execute(item);

        assertThat(item.getProgress().get()).isEqualTo(1);
    }

    @Test
    @DisplayName("clickhouse：休眠配置为空时只记日志，下一个分区照删")
    void clickhouseSurvivesBadSleep() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();
        config.setSleep(null);
        config.setDatabaseName("fdc_dev");
        item.setPartition(Arrays.asList("20230101", "20230102"));

        click.execute(item);

        verify(jdbcTemplate, times(2)).execute(anyString());
    }

    @Test
    @DisplayName("clickhouse：重试等待被中断时恢复中断标记并退出")
    void clickhouseStopsWhenRetryInterrupted() {
        ArchiveClickhouseExecutor click = new ArchiveClickhouseExecutor();
        config.setDatabaseName("fdc_dev");
        config.setRetries(5);
        item.setPartition(Collections.singletonList("20230101"));
        doThrow(new IllegalStateException("boom")).when(jdbcTemplate).execute(anyString());
        Thread.currentThread().interrupt();
        try {
            click.execute(item);
            assertThat(item.getRetries().get()).isEqualTo(1);
        } finally {
            // 清掉中断标记，避免影响同线程后续用例
            Thread.interrupted();
        }
    }
}
