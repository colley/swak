package com.swak.test.archiver;

import com.swak.archiver.common.SwakTemplateExecutorImpl;
import com.swak.archiver.conf.AnalyzeEnum;
import com.swak.archiver.conf.ArchiveConfig;
import com.swak.archiver.conf.ArchiveItem;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.springframework.jdbc.support.rowset.SqlRowSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 归档模块的基础件：上下文载体、表优化枚举、模板执行器（用 H2 跑真实 SQL）。
 */
class ArchiveSupportTest {

    private DriverManagerDataSource dataSource;

    @BeforeEach
    void setUp() {
        // 每个用例一个独立内存库，避免表结构互相影响
        dataSource = new DriverManagerDataSource(
                "jdbc:h2:mem:archiver_" + System.nanoTime() + ";DB_CLOSE_DELAY=-1", "sa", "");
    }

    @Test
    @DisplayName("ArchiveItem 初始化各类计数器与开始时间")
    void archiveItemInitializesCounters() {
        ArchiveItem item = new ArchiveItem(new ArchiveConfig());

        assertThat(item.getProgress().get()).isZero();
        assertThat(item.getRetries().get()).isZero();
        assertThat(item.getDelNum().get()).isZero();
        assertThat(item.getRepeatNum().get()).isZero();
        assertThat(item.getDataCount()).isZero();
        assertThat(item.getStartTime()).isPositive();
        assertThat(item.getConfig()).isNotNull();
    }

    @Test
    @DisplayName("表优化枚举的 opt 与作用表范围")
    void analyzeEnumCarriesTargets() {
        assertThat(AnalyzeEnum.ANALYZE.opt).isEqualTo("ANALYZE");
        assertThat(AnalyzeEnum.ANALYZE.target).isEqualTo(AnalyzeEnum.ANALYZE_TBL.ALL);
        assertThat(AnalyzeEnum.ANALYZE_SOURCE.target).isEqualTo(AnalyzeEnum.ANALYZE_TBL.SOURCE);
        assertThat(AnalyzeEnum.ANALYZE_DEST.target).isEqualTo(AnalyzeEnum.ANALYZE_TBL.DEST);
        assertThat(AnalyzeEnum.OPTIMIZE.opt).isEqualTo("OPTIMIZE");
        assertThat(AnalyzeEnum.OPTIMIZE_SOURCE.target).isEqualTo(AnalyzeEnum.ANALYZE_TBL.SOURCE);
        assertThat(AnalyzeEnum.OPTIMIZE_DEST.target).isEqualTo(AnalyzeEnum.ANALYZE_TBL.DEST);
        assertThat(AnalyzeEnum.NONE.target).isNull();
        assertThat(AnalyzeEnum.valueOf("ANALYZE")).isSameAs(AnalyzeEnum.ANALYZE);
    }

    @Test
    @DisplayName("ArchiveConfig 的默认值：保留原表、批次执行、limit 无限制")
    void archiveConfigDefaults() {
        ArchiveConfig config = new ArchiveConfig();

        assertThat(config.getWhere()).isEqualTo("where 1=1");
        assertThat(config.isArchive()).isTrue();
        assertThat(config.isPurge()).isTrue();
        assertThat(config.isBulk()).isTrue();
        assertThat(config.isClickhouseDb()).isFalse();
        assertThat(config.getProgressSize()).isEqualTo(Integer.MAX_VALUE);
        assertThat(config.getRetries()).isEqualTo(2);
        assertThat(config.getSleep()).isEqualTo(5000L);
    }

    @Test
    @DisplayName("模板执行器：真实执行查询、count、maxId、rowSet 与更新")
    void templateExecutorRunsRealSql() {
        SwakTemplateExecutorImpl executor = new SwakTemplateExecutorImpl(dataSource, true);

        assertThat(executor.getTransactionTemplate()).isNotNull();
        assertThat(executor.getJdbcTemplate().getDataSource()).isSameAs(dataSource);

        executor.execute("create table trace_src (id bigint primary key, name varchar(32))");
        executor.execute("insert into trace_src values (1,'a'),(2,'b')");

        assertThat(executor.findTotalCount("select count(1) from trace_src")).isEqualTo(2);
        assertThat(executor.findMaxId("select max(id) from trace_src")).isEqualTo(2L);

        SqlRowSet rowSet = executor.queryForRowSet("select id,name from trace_src order by id");
        assertThat(rowSet.next()).isTrue();
        assertThat(rowSet.getString("name")).isEqualTo("a");

        assertThat(executor.batchUpdate("insert into trace_src values (3,'c')")).isEqualTo(1);
    }

    @Test
    @DisplayName("模板执行器：非 mysql 模式不建事务模板")
    void templateExecutorWithoutTransaction() {
        SwakTemplateExecutorImpl executor = new SwakTemplateExecutorImpl(dataSource, false);

        assertThat(executor.getTransactionTemplate()).isNull();
        assertThat(executor.getJdbcTemplate()).isNotNull();
    }
}
