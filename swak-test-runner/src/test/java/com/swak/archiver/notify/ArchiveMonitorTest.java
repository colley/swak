package com.swak.archiver.notify;

import com.swak.archiver.conf.ArchiveConfig;
import com.swak.archiver.conf.ArchiveLog;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 归档结果汇总文案：mysql / clickhouse、成功 / 失败、归档 / 删除 的组合。
 */
class ArchiveMonitorTest {

    static class CapturingMonitor extends AbstractArchiveMonitor {

        String message;

        @Override
        public void _monitor(String monitorLog) {
            this.message = monitorLog;
        }
    }

    private final CapturingMonitor monitor = new CapturingMonitor();

    private ArchiveLog.ArchiveLogBuilder logBuilder(ArchiveConfig config) {
        return ArchiveLog.builder().config(config).maxId(100L).dataCount(10).remainCount(5).limit(10)
                .progressSize(3).delTotalNum(2).repeatNum(1).retries(0).costTime("12ms")
                .startTime(new Date()).endTime(new Date()).sendEmail(false)
                .recipients(new HashSet<>(Collections.singletonList("a@x.com")));
    }

    @Test
    @DisplayName("mysql 归档成功：带目标表、归档总数、重复数、是否删除")
    void mysqlArchiveSuccess() {
        ArchiveConfig config = new ArchiveConfig();
        config.setSrcTblName("trace_src");
        config.setDesTblName("trace_des");
        config.setDatabaseName("fdc_dev");
        config.setWhere("where 1=1");

        monitor.monitor(logBuilder(config).succ(true).build());

        assertThat(monitor.message)
                .contains("归档数据成功汇总")
                .contains("调度类型 : 归档")
                .contains("数据库类型 : mysql")
                .contains("数据库 : fdc_dev")
                .contains("当前归档表 : trace_src")
                .contains("目标表 : trace_des")
                .contains("未归档数 : 5")
                .contains("归档总数 : 3")
                .contains("归档重复总数 : 1")
                .contains("是否删除归档表数据 : true")
                .contains("where条件: where 1=1")
                .doesNotContain("异常信息");
    }

    @Test
    @DisplayName("mysql 删除失败：带未删除数、异常信息，不带目标表")
    void mysqlDeleteFailure() {
        ArchiveConfig config = new ArchiveConfig();
        config.setArchive(false);
        config.setSrcTblName("trace_src");
        config.setDesTblName("trace_des");

        monitor.monitor(logBuilder(config).succ(false).traceInfo("boom").build());

        assertThat(monitor.message)
                .contains("清除历史数据失败")
                .contains("调度类型 : 历史数据清除")
                .contains("未删除数:5")
                .contains("异常信息: boom")
                .doesNotContain("目标表")
                .doesNotContain("归档总数");
    }

    @Test
    @DisplayName("clickhouse 归档成功：分区用逗号拼接")
    void clickhouseArchiveSuccess() {
        ArchiveConfig config = new ArchiveConfig();
        config.setClickhouseDb(true);
        config.setSrcTblName("trace_data_local");
        config.setDesTblName("trace_data_archive");
        config.setDatabaseName("fdc_dev");

        monitor.monitor(logBuilder(config).succ(true).partition(Arrays.asList("20230101", "20230102")).build());

        assertThat(monitor.message)
                .contains("数据库类型 : clickhouse")
                .contains("元数据表 : trace_data_local")
                .contains("归档分区 : 20230101,20230102")
                .contains("目标表 : trace_data_archive");
    }

    @Test
    @DisplayName("clickhouse 删除失败：分区为空时按空串处理，不抛空指针")
    void clickhouseDeleteFailureWithoutPartition() {
        ArchiveConfig config = new ArchiveConfig();
        config.setArchive(false);
        config.setClickhouseDb(true);
        config.setSrcTblName("trace_data_local");

        assertThatCode(() -> monitor.monitor(logBuilder(config).succ(false).traceInfo("boom").partition(null).build()))
                .doesNotThrowAnyException();

        assertThat(monitor.message)
                .contains("清除历史数据失败")
                .contains("删除分区:")
                .contains("异常信息: boom");
    }

    @Test
    @DisplayName("默认日志监控直接输出，不做任何转换")
    void logMonitorWritesMessage() {
        ArchiveLogMonitor logMonitor = new ArchiveLogMonitor();

        assertThatCode(() -> {
            logMonitor._monitor("hello");
            logMonitor.monitor(logBuilder(new ArchiveConfig()).succ(true).build());
        }).doesNotThrowAnyException();
    }
}
