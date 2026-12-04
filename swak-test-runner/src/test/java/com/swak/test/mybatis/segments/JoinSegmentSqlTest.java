package com.swak.test.mybatis.segments;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.segments.*;
import com.swak.jdbc.toolkit.JdbcRestrictions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * join 侧片段：{@link TableJoinSegment} / {@link SqlJoinSegment} / {@link OnSqlSegment}。
 * <p>
 * `SwakQuery` 的连表能力都落在这几个类上，之前只有 `QueryWrapper` 的整条 SQL 间接覆盖。
 */
@DisplayName("JOIN 片段")
class JoinSegmentSqlTest {

    private static ParamNameValuePairs pairs() {
        return new ParamNameValuePairTranslator();
    }

    @Test
    @DisplayName("TableJoinSegment 单条件按原样输出，双条件按等值拼装")
    void tableJoinConditions() {
        TableJoinSegment single = new TableJoinSegment(SqlKeyword.LEFT_JOIN, "t_dept", new String[]{"t.dept_id = d.id"});
        assertThat(single.getSqlSegment(pairs())).contains("LEFT JOIN t_dept").contains("ON t.dept_id = d.id");
        assertThat(single.getSqlKeyword()).isEqualTo(SqlKeyword.LEFT_JOIN);

        TableJoinSegment pair = new TableJoinSegment(SqlKeyword.INNER_JOIN, "t_dept", new String[]{"t.dept_id", "d.id"});
        assertThat(pair.getSqlSegment(pairs())).contains("INNER JOIN t_dept").contains("ON t.dept_id=d.id");

        // 空条件数组不设置 onClause，渲染时 NPE 是当前行为，这里不构造该场景
        assertThat(pair.toString()).contains("INNER JOIN");
    }

    @Test
    @DisplayName("TableJoinSegment 的静态工厂覆盖 join / left / right / inner 与 where 追加")
    void tableJoinFactories() {
        String[] on = {"t.dept_id", "d.id"};

        assertThat(TableJoinSegment.leftJoin("t_dept", on).getSqlSegment(pairs())).contains("LEFT JOIN");
        assertThat(TableJoinSegment.rightJoin("t_dept", on).getSqlSegment(pairs())).contains("RIGHT JOIN");
        assertThat(TableJoinSegment.join("t_dept", on).getSqlSegment(pairs())).contains("JOIN");
        assertThat(TableJoinSegment.innerJoin("t_dept", on).getSqlSegment(pairs())).contains("INNER JOIN");

        assertThat(TableJoinSegment.leftJoin("t_dept", "d", "t.dept_id", "d.id").getSqlSegment(pairs()))
                .contains("LEFT JOIN t_dept d ON");
        assertThat(TableJoinSegment.rightJoin("t_dept", "d", on).getSqlSegment(pairs())).contains("t_dept d ON");
        assertThat(TableJoinSegment.join("t_dept", "d", on).getSqlSegment(pairs())).contains("JOIN t_dept d ON");
        assertThat(TableJoinSegment.innerJoin("t_dept", "d", on).getSqlSegment(pairs())).contains("INNER JOIN t_dept d ON");

        SqlSegment[] scope = {JdbcRestrictions.eq("d.status", 1)};
        assertThat(TableJoinSegment.leftJoin("t_dept", "d", on, scope).getSqlSegment(pairs()))
                .contains("ON t.dept_id=d.id").contains("AND d.status=#{dstatus}");
        assertThat(TableJoinSegment.rightJoin("t_dept", "d", on, scope).getSqlSegment(pairs())).contains("RIGHT JOIN");
        assertThat(TableJoinSegment.join("t_dept", "d", on, scope).getSqlSegment(pairs())).contains("AND d.status");
        assertThat(TableJoinSegment.innerJoin("t_dept", "d", on, scope).getSqlSegment(pairs())).contains("INNER JOIN");
        assertThat(TableJoinSegment.join("t_dept", "d", on, scope, SqlKeyword.FULL_JOIN).getSqlSegment(pairs()))
                .contains("FULL JOIN");

        // where 为空时不追加 AND
        assertThat(TableJoinSegment.join("t_dept", "d", on, new SqlSegment[0]).getSqlSegment(pairs()))
                .doesNotContain("AND");

        TableJoinSegment manual = new TableJoinSegment(SqlKeyword.JOIN, "t_dept", "d", on);
        manual.where(JdbcRestrictions.eq("d.status", 2)).where(new SqlSegment[0]);
        assertThat(manual.getSqlSegment(pairs())).contains("AND d.status=#{dstatus}");
    }

    @Test
    @DisplayName("SqlJoinSegment 把子查询包成 (select...) 作为连表对象")
    void sqlJoinSegment() {
        SelectSegment sub = new MergeFromSegments().select("id").from("t_user");
        String[] on = {"d.user_id", "u.id"};

        assertThat(SqlJoinSegment.leftJoin("u", sub, on).getSqlSegment(pairs()))
                .contains("LEFT JOIN (").contains(") u ON").contains("d.user_id=u.id");
        assertThat(SqlJoinSegment.rightJoin("u", sub, on).getSqlSegment(pairs())).contains("RIGHT JOIN (");
        assertThat(SqlJoinSegment.join("u", sub, on).getSqlSegment(pairs())).contains("JOIN (");
        assertThat(SqlJoinSegment.innerJoin("u", sub, on).getSqlSegment(pairs())).contains("INNER JOIN (");

        SqlJoinSegment withScope = new SqlJoinSegment(SqlKeyword.LEFT_JOIN, "u", sub, on);
        withScope.where(JdbcRestrictions.eq("u.status", 1)).where(new SqlSegment[0]);
        assertThat(withScope.getSqlSegment(pairs())).contains("AND u.status=#{ustatus}");
    }

    @Test
    @DisplayName("OnSqlSegment 拼接 别名.字段 等值，比较符可换")
    void onSqlSegment() {
        assertThat(OnSqlSegment.on("t", "dept_id", "d", "id").getSqlSegment(pairs())).isEqualTo("t.dept_id=d.id");
        assertThat(OnSqlSegment.on("t", "dept_id", "d", "id", SqlKeyword.NE).getSqlSegment(pairs()))
                .isEqualTo("t.dept_id<>d.id");

        OnSqlSegmentList list = new OnSqlSegmentList();
        assertThat(list.getSqlKeyword()).isEqualTo(SqlKeyword.AND);
        assertThat(list.getSqlSegment(pairs())).isEmpty();

        list.on("t", "dept_id", "d", "id").on("t.dept_id", "d.id");
        String sql = list.getSqlSegment(pairs());
        assertThat(sql).contains("t.dept_id=d.id").contains(" AND ").hasSizeGreaterThan(20);
    }
}
