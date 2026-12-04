package com.swak.test.mybatis.segments;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.common.dto.PageInfo;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.segments.*;
import com.swak.jdbc.toolkit.JdbcRestrictions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;


import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 表达式类片段：CASE WHEN、函数、属性比较、分页、NOT、常量、子查询 IN。
 * <p>
 * 都是 `JdbcRestrictions` 暴露出去的条件构造原料，之前没有任何用例。
 */
@DisplayName("表达式片段")
class ExpressionSegmentSqlTest {

    private static ParamNameValuePairs pairs() {
        return new ParamNameValuePairTranslator();
    }

    @Test
    @DisplayName("FunctionSqlSegment 单函数渲染占位符，双函数直接拼两侧")
    void functionSegment() {
        FunctionSqlSegment.FunctionBody body =
                new FunctionSqlSegment.FunctionBody("DATE_FORMAT", "?,?", new Object[]{"2026-01-01", "%Y"});
        assertThat(body.getSqlSegment(pairs())).isEqualTo("DATE_FORMAT(#{APPLY},#{APPLY2})");
        assertThat(body.toString()).isEqualTo("DATE_FORMAT(?,?)");

        FunctionSqlSegment eqValue = JdbcRestrictions.eq(body, "2026");
        assertThat(eqValue.getSqlSegment(pairs())).contains("DATE_FORMAT(").contains("=#{functionMode}");
        assertThat(eqValue.toString()).contains("=").contains("2026");
        assertThatThrownBy(eqValue::getProperty).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> eqValue.setProperty("x")).isInstanceOf(UnsupportedOperationException.class);

        FunctionSqlSegment.FunctionBody other = new FunctionSqlSegment.FunctionBody("UPPER", "name");
        assertThat(JdbcRestrictions.eq(body, other).getSqlSegment(pairs()))
                .contains("DATE_FORMAT(").contains("=UPPER(name)");

        assertThat(FunctionSqlSegment.FunctionBody.neFunc("LOWER", "name").toString()).isEqualTo("LOWER(name)");
        assertThat(FunctionSqlSegment.FunctionBody.neFunc("LOWER", "?", new Object[]{"a"}).getSqlSegment(pairs()))
                .isEqualTo("LOWER(#{APPLY})");
    }

    @Test
    @DisplayName("SingleFuncSegment 的函数名与字段顺序不能颠倒")
    void singleFuncSegment() {
        assertThat(JdbcRestrictions.leftFunction("FIND_IN_SET", "task_list", "2").getSqlSegment(pairs()))
                .isEqualTo("FIND_IN_SET(task_list,#{task_list})");
        assertThat(JdbcRestrictions.rightFunction("FIND_IN_SET", "task_list", "2").getSqlSegment(pairs()))
                .isEqualTo("FIND_IN_SET(#{task_list},task_list)");

        SingleFuncSegment manual = new SingleFuncSegment("task_list", "FIND_IN_SET", "2", true);
        assertThat(manual.toString()).contains("FIND_IN_SET(");
    }

    @Test
    @DisplayName("PropertySegment 支持普通比较与 BETWEEN 三段式")
    void propertySegment() {
        assertThat(JdbcRestrictions.eqProperty("t.dept_id", "d.id").getSqlSegment(pairs()))
                .isEqualTo("t.dept_id=d.id");
        assertThat(JdbcRestrictions.neProperty("t.dept_id", "d.id").getSqlSegment(pairs()))
                .isEqualTo("t.dept_id<>d.id");
        assertThat(JdbcRestrictions.geProperty("a", "b").getSqlSegment(pairs())).isEqualTo("a>=b");
        assertThat(JdbcRestrictions.betweenProperty("a", "b", "c").getSqlSegment(pairs()))
                .contains("a BETWEEN b").contains("AND").contains("c");
    }

    @Test
    @DisplayName("CaseSegment 渲染 CASE WHEN ... THEN ... END = 值")
    void caseSegment() {
        CaseSegment.WhenExpression whenOne =
                CaseSegment.WhenExpression.whenValue(JdbcRestrictions.eq("status", 1), "A");
        CaseSegment seg = new CaseSegment(new CaseSegment.WhenExpression[]{whenOne}, "A", SqlKeyword.EQ);

        String sql = seg.getSqlSegment(pairs());
        assertThat(sql).startsWith("(CASE ").contains("WHEN ").contains("status=#{status}")
                .contains("THEN #{WHEN}").contains("END)").contains("=#{caseExpress}");

        // 多条件 when 需要用括号包住
        CaseSegment.WhenExpression multi = CaseSegment.WhenExpression.whenValue(
                new SqlSegment[]{JdbcRestrictions.eq("a", 1), JdbcRestrictions.eq("b", 2)}, "X");
        assertThat(multi.getSqlSegment(pairs())).contains("(a=#{a} AND b=#{b})").contains("THEN #{WHEN}");

        // 直接取属性名作为 THEN 的右值
        CaseSegment.WhenExpression property =
                CaseSegment.WhenExpression.whenProperty(JdbcRestrictions.eq("flag", 1), "other_column");
        assertThat(property.getSqlSegment(pairs())).contains("THEN other_column").doesNotContain("#{WHEN}");

        CaseSegment built = new CaseSegment(null, "B", SqlKeyword.EQ);
        built.add(whenOne).add(null);
        assertThat(built.getSqlSegment(pairs())).contains("CASE ").contains("THEN #{WHEN}");

        CaseSegment empty = new CaseSegment(new CaseSegment.WhenExpression[0], "C", SqlKeyword.EQ);
        assertThatThrownBy(empty::getProperty).isInstanceOf(UnsupportedOperationException.class);
        assertThatThrownBy(() -> empty.setProperty("x")).isInstanceOf(UnsupportedOperationException.class);

        assertThat(CaseSegment.WhenExpression.whenProperty(new SqlSegment[]{}, "p").getSqlSegment(pairs()))
                .contains("THEN p");
        assertThat(CaseSegment.WhenExpression.whenProperty(JdbcRestrictions.eq("a", 1), "p")).isNotNull();
        assertThat(CaseSegment.WhenExpression.whenValue(new SqlSegment[]{}, "v")).isNotNull();
    }

    @Test
    @DisplayName("CaseSegment#add 忽略 null，多条件拼接用 AND")
    void caseSegmentAdd() {
        CaseSegment.WhenExpression when = CaseSegment.WhenExpression.whenValue(JdbcRestrictions.eq("a", 1), "v");
        when.addWhen(JdbcRestrictions.eq("b", 2)).addWhen(null);
        assertThat(when.getSqlSegment(pairs())).contains("AND").contains("b=#{b}");
    }

    @Test
    @DisplayName("分页与 limit 片段")
    void pageSegments() {
        assertThat(JdbcRestrictions.limit(0, 10).getSqlSegment(pairs()))
                .isEqualTo(" LIMIT #{limitStartPos},#{limitPageSize}");
        assertThat(JdbcRestrictions.limit(new PageInfo(2, 20)).getSqlSegment(pairs()))
                .contains("LIMIT").contains("limitStartPos");

        // 非 LIMIT 关键字不输出（方言可能复用该类）
        assertThat(new PageSegment(0, 10, SqlKeyword.APPLY).getSqlSegment(pairs())).isEmpty();
        assertThat(LimitSegment.limit(5).getSqlSegment(pairs())).isEqualTo(" LIMIT #{limit}");
    }

    @Test
    @DisplayName("NOT / 常量 / COMBINE 片段")
    void miscSegments() {
        assertThat(JdbcRestrictions.not(JdbcRestrictions.eq("a", 1)).getSqlSegment(pairs()))
                .startsWith("not (").endsWith(")");
        assertThat(JdbcRestrictions.not(null).getSqlSegment(pairs())).isEmpty();

        assertThat(JdbcRestrictions.asConst("1=1").getSqlSegment(pairs())).isEqualTo("1=1");

        SqlSegment eq = JdbcRestrictions.eq("a", 1);
        assertThat(CombineSqlSegment.combine(SqlKeyword.AND, eq).getSqlSegment(pairs()))
                .isEqualTo("AND a=#{a}");
        assertThat(CombineSqlSegment.combine(SqlKeyword.AND, eq).getSqlKeyword()).isEqualTo(SqlKeyword.AND);
        assertThat(CombineSqlSegment.combine(null, eq).getSqlSegment(pairs())).isEmpty();
        assertThat(CombineSqlSegment.combine(SqlKeyword.AND, null).getSqlSegment(pairs())).isEmpty();

        CombineSqlSegment mutable = CombineSqlSegment.combine(SqlKeyword.OR, eq);
        mutable.setSqlSegment(JdbcRestrictions.eq("b", 2));
        assertThat(mutable.getSqlSegment(pairs())).isEqualTo("OR b=#{b}");
    }

    @Test
    @DisplayName("SubSelectSegment 生成 字段 IN (子查询)")
    void subSelectSegment() {
        SelectSegment sub = new MergeFromSegments().select("id").from("t_user");
        assertThat(JdbcRestrictions.in("dept_id", sub).getSqlSegment(pairs()))
                .isEqualTo("dept_id IN (id FROM t_user)");
        assertThat(JdbcRestrictions.notIn("dept_id", sub).getSqlSegment(pairs()))
                .isEqualTo("dept_id NOT IN (id FROM t_user)");
        assertThat(JdbcRestrictions.in("dept_id", sub).toString()).contains("dept_id");
    }
}
