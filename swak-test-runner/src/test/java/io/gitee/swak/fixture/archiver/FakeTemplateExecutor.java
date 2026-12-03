package io.gitee.swak.fixture.archiver;

import com.swak.archiver.common.SwakTemplateExecutor;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.support.rowset.SqlRowSet;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.TransactionStatus;
import org.springframework.transaction.support.SimpleTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * 归档执行器用的假模板执行器：记录生成的 SQL，按队列返回行数，
 * 事务用真实的 TransactionTemplate + 桩事务管理器，这样回调、回滚标记都会被真正执行到。
 */
public class FakeTemplateExecutor implements SwakTemplateExecutor {

    /** 只统计提交/回滚次数，不连库 */
    public static class CountingTxManager implements PlatformTransactionManager {

        public int committed;

        public int rollbacked;

        @Override
        public TransactionStatus getTransaction(TransactionDefinition definition) {
            return new SimpleTransactionStatus(true);
        }

        @Override
        public void commit(TransactionStatus status) {
            committed++;
        }

        @Override
        public void rollback(TransactionStatus status) {
            rollbacked++;
        }
    }

    private final JdbcTemplate jdbcTemplate;

    private final CountingTxManager txManager = new CountingTxManager();

    private final TransactionTemplate transactionTemplate = new TransactionTemplate(txManager);

    /** find/query 类方法收到的 SQL */
    public final List<String> queriedSql = new ArrayList<>();

    /** 走 SwakTemplateExecutor#execute 的 SQL */
    public final List<String> executedSql = new ArrayList<>();

    /** 走 SwakTemplateExecutor#batchUpdate 的 SQL */
    public final List<String> updatedSql = new ArrayList<>();

    /** 每次 batchUpdate 返回的行数，空了就用 updateRows */
    public final Deque<Integer> updateRowsQueue = new ArrayDeque<>();

    /** 每次 queryForRowSet 返回的结果集，空了就用 rowSet */
    public final Deque<SqlRowSet> rowSetQueue = new ArrayDeque<>();

    public Integer totalCount = 0;

    public Long maxId = 1L;

    public SqlRowSet rowSet;

    public int updateRows = 1;

    public RuntimeException failure;

    public FakeTemplateExecutor(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    public CountingTxManager txManager() {
        return txManager;
    }

    private void maybeFail() {
        if (failure != null) {
            throw failure;
        }
    }

    @Override
    public TransactionTemplate getTransactionTemplate() {
        return transactionTemplate;
    }

    @Override
    public JdbcTemplate getJdbcTemplate() {
        return jdbcTemplate;
    }

    @Override
    public void execute(String sql) {
        executedSql.add(sql);
        maybeFail();
    }

    @Override
    public Integer findTotalCount(String sql) {
        queriedSql.add(sql);
        maybeFail();
        return totalCount;
    }

    @Override
    public Long findMaxId(String sql) {
        queriedSql.add(sql);
        maybeFail();
        return maxId;
    }

    @Override
    public SqlRowSet queryForRowSet(String sql) {
        queriedSql.add(sql);
        maybeFail();
        return rowSetQueue.isEmpty() ? rowSet : rowSetQueue.poll();
    }

    @Override
    public int batchUpdate(String sql) {
        updatedSql.add(sql);
        maybeFail();
        return updateRowsQueue.isEmpty() ? updateRows : updateRowsQueue.poll();
    }
}
