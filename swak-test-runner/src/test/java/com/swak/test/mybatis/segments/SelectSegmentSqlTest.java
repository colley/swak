package com.swak.test.mybatis.segments;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.segments.*;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * SELECT 侧片段：{@link MergeFromSegments} / {@link SelectSqlSegment} / from / 列片段。
 * <p>
 * 这些都是 `SwakQuery#select(...)` 与子查询的直接实现，之前完全没有用例，
 * 只靠 `QueryWrapper` 的整条 SQL 断言间接覆盖不到。
 */
@DisplayName("SELECT 片段")
class SelectSegmentSqlTest {

    private static ParamNameValuePairs pairs() {
        return new ParamNameValuePairTranslator();
    }

    @Test
    @DisplayName("MergeFromSegments 的列重载：单列、逗号分隔、带点、带表别名")
    void mergeSelectOverloads() {
        MergeFromSegments seg = new MergeFromSegments();
        assertThat(seg.hasSelectColumn()).isFalse();
        assertThat(seg.getSqlSegment(pairs())).isEmpty();
        assertThat(seg.getSqlKeyword()).isEqualTo(SqlKeyword.APPLY);

        seg.select("id");
        assertThat(seg.getSqlSegment(pairs())).isEqualTo("id FROM ");

        assertThat(new MergeFromSegments().select("id,age").getSqlSegment(pairs())).startsWith("id,age");
        // 已经带表前缀的列不再补别名
        assertThat(new MergeFromSegments().select("t.id").getSqlSegment(pairs())).startsWith("t.id");
        // 调用方给出表别名时补前缀
        assertThat(new MergeFromSegments().select("id", "u").getSqlSegment(pairs())).startsWith("u.id");
        // 注意：三参数重载 (column, aliasName, tableAlias) 优先于 (tableAlias, columns...)，
        // 想按「表别名 + 多列」使用必须显式传数组。
        assertThat(new MergeFromSegments().select("u", "id", "age").getSqlSegment(pairs())).startsWith("age.u AS id");
        assertThat(new MergeFromSegments().select("u", new String[]{"id", "age"}).getSqlSegment(pairs()))
                .startsWith("u.id,u.age");
        assertThat(new MergeFromSegments().select("u", Arrays.asList("id", "age")).getSqlSegment(pairs()))
                .startsWith("u.id,u.age");
        assertThat(new MergeFromSegments().select("id", "userId", "u").getSqlSegment(pairs()))
                .startsWith("u.id AS userId");
        assertThat(new MergeFromSegments().select(Collections.emptyList()).getSqlSegment(pairs())).isEmpty();
        assertThat(new MergeFromSegments().select("u", Collections.emptyList()).getSqlSegment(pairs())).isEmpty();
        assertThat(new MergeFromSegments().select((String[]) null).getSqlSegment(pairs())).isEmpty();
        assertThat(new MergeFromSegments().select((String) null).getSqlSegment(pairs())).isEmpty();
    }

    @Test
    @DisplayName("MergeFromSegments 的列片段重载与 from / join 拼接")
    void mergeColumnsFromAndJoin() {
        MergeFromSegments seg = new MergeFromSegments();
        seg.select(AliasColumnSegment.as("id"), AliasColumnSegment.as("age"));
        seg.select((ColumnSegment[]) new ColumnSegment[0]); // 空数组不改变结果
        seg.from(TableFromSegment.from("t_user"));
        seg.join(TableJoinSegment.leftJoin("t_dept", "d", new String[]{"t.dept_id", "d.id"}));
        seg.join(null);

        assertThat(seg.hasSelectColumn()).isTrue();
        assertThat(seg.getFromSegments()).hasSize(1);
        String sql = seg.getSqlSegment(pairs());
        assertThat(sql).startsWith("id,age").contains("FROM ").contains("t_user").contains("LEFT JOIN");
    }

    @Test
    @DisplayName("SelectSegment 的默认方法补出 from / join")
    void selectSegmentDefaults() {
        SelectSegment seg = new MergeFromSegments();
        seg.select("id").from("t_user");
        assertThat(seg.getSqlSegment(pairs())).contains("FROM ").contains("t_user");

        SelectSegment joined = new MergeFromSegments();
        joined.select("id").from("t_user")
                .join("t_dept", "t.dept_id = d.id")
                .leftJoin("t_dept", "t.dept_id = d.id")
                .rightJoin("t_dept", "t.dept_id = d.id")
                .innerJoin("t_dept", "t.dept_id = d.id");
        String sql = joined.getSqlSegment(pairs());
        assertThat(sql).contains("JOIN ").contains("LEFT JOIN ")
                .contains("RIGHT JOIN ").contains("INNER JOIN ");
    }

    @Test
    @DisplayName("SelectSqlSegment 按默认别名补齐列，逗号串会逐列补前缀")
    void selectSqlSegment() {
        SelectSqlSegment seg = new SelectSqlSegment();
        assertThat(seg.getSqlSegment(pairs())).isEmpty();

        seg.select("id");
        assertThat(seg.getSqlSegment(pairs())).contains(" SELECT ").contains("t.id");

        assertThat(new SelectSqlSegment().select("id,age").getSqlSegment(pairs())).contains("t.id,t.age");
        seg.select("id", "userId", "u");
        seg.select("t.id");
        seg.select(Collections.singletonList(AliasColumnSegment.as("x")));

        String sql = seg.select(new String[]{"id", "age"}).from(TableFromSegment.from("t_user")).getSqlSegment(pairs());
        assertThat(sql).contains("t_user t").contains("u.id AS userId").contains("t.id,t.age");

        SelectSqlSegment conditioned = new SelectSqlSegment();
        conditioned.select("id").from(TableFromSegment.from("t_user")).eq("age", 1);
        assertThat(conditioned.getSqlSegment(pairs())).contains("WHERE").contains("t.age=#{tage}");
    }

    @Test
    @DisplayName("SelectSqlSegment 的嵌套条件走 instance()")
    void selectSqlSegmentNested() {
        SelectSqlSegment seg = new SelectSqlSegment();
        seg.select("id").from(TableFromSegment.from("t_user"))
                .eq("age", 1)
                .or(sql -> sql.eq("age", 2).eq("name", "colley"));

        String sql = seg.getSqlSegment(pairs());
        assertThat(sql).contains("WHERE").contains(" OR ").contains("t.name=#{tname}");
        assertThat(sql).doesNotContain("WHERE  WHERE");
    }

    @Test
    @DisplayName("TableFromSegment 与 SqlFromSegment 的别名处理")
    void fromSegments() {
        TableFromSegment table = TableFromSegment.from("t_user");
        assertThat(table.getSqlSegment(pairs())).isEqualTo("t_user");
        assertThat(table.getTableName()).isEqualTo("t_user");
        table.setAlias("t");
        assertThat(table.getAlias()).isEqualTo("t");
        assertThat(table.getSqlSegment(pairs())).isEqualTo("t_user t");

        SelectSegment sub = new MergeFromSegments().select("id").from("t_user");
        SqlFromSegment sqlFrom = SqlFromSegment.from(sub, "s");
        assertThat(sqlFrom.getAlias()).isEqualTo("s");
        assertThat(sqlFrom.getSqlSegment(pairs())).startsWith("(").endsWith(") s");
        sqlFrom.setAlias("s2");
        assertThat(sqlFrom.getSqlSegment(pairs())).endsWith(") s2");
    }

    @Test
    @DisplayName("ListColumnSegment 合并多列，空数组得到空串")
    void listColumnSegment() {
        assertThat(ListColumnSegment.column("id", "age").getSqlSegment(pairs())).isEqualTo("id,age");
        ListColumnSegment list = new ListColumnSegment();
        list.addColumn("id");
        list.addColumn();
        assertThat(list.getSqlSegment(pairs())).isEqualTo("id");
        assertThat(new ListColumnSegment().getSqlSegment(pairs())).isEmpty();
    }

    @Test
    @DisplayName("ConstColumnSegment 把常量渲染成带引号字面量，null 渲染成 NULL")
    void constColumnSegment() {
        assertThat(ConstColumnSegment.constant("x").getSqlSegment(pairs())).isEqualTo("'x'");
        assertThat(ConstColumnSegment.constant(2).getSqlSegment(pairs())).isEqualTo("'2'");
        assertThat(ConstColumnSegment.constant(null).getSqlSegment(pairs())).isEqualTo("NULL");
        assertThat(new ConstColumnSegment().getSqlSegment(pairs())).isEqualTo("NULL");
        assertThat(ConstColumnSegment.constant("x").getSqlKeyword()).isEqualTo(SqlKeyword.APPLY);
    }
}
