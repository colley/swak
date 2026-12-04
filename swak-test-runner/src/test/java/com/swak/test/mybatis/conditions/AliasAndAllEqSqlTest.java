package com.swak.test.mybatis.conditions;

import com.swak.jdbc.conditions.query.LambdaQueryWrapper;
import com.swak.jdbc.metadata.SFunction;
import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiPredicate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 带显式别名的条件重载，以及 {@code allEq} 系列。
 * <p>这些重载此前几乎无测试，{@code like} 家族的别名参数还曾被悄悄丢掉。</p>
 */
@DisplayName("别名条件与 allEq")
class AliasAndAllEqSqlTest {

    private static LambdaQueryWrapper<UserEntity> wrapper() {
        return new QueryWrapper<>(UserEntity.class).lambda();
    }

    @Test
    @DisplayName("比较类条件带别名时用别名做前缀")
    void compareWithAlias() {
        assertThat(wrapper().eq(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age=#{uage}");
        assertThat(wrapper().ne(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age<>#{uage}");
        assertThat(wrapper().gt(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age>#{uage}");
        assertThat(wrapper().ge(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age>=#{uage}");
        assertThat(wrapper().lt(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age<#{uage}");
        assertThat(wrapper().le(true, "u", UserEntity::getAge, 1).getSqlSegment())
                .contains("u.age<=#{uage}");
    }

    @Test
    @DisplayName("like 家族带别名时同样使用该别名")
    void likeWithAlias() {
        assertThat(wrapper().like(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name LIKE")
                .doesNotContain("t.user_name");
        assertThat(wrapper().notLike(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name NOT LIKE");
        assertThat(wrapper().likeLeft(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name LIKE");
        assertThat(wrapper().notLikeLeft(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name NOT LIKE");
        assertThat(wrapper().likeRight(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name LIKE");
        assertThat(wrapper().notLikeRight(true, "u", UserEntity::getUserName, "bo").getSqlSegment())
                .contains("u.user_name NOT LIKE");
    }

    @Test
    @DisplayName("like 的不同匹配模式生成不同的 CONCAT 包装")
    void likeModes() {
        // DEFAULT 原样绑定，LEFT 只补前缀，RIGHT 只补后缀。
        String full = wrapper().like(UserEntity::getUserName, "bo").getSqlSegment();
        String left = wrapper().likeLeft(UserEntity::getUserName, "bo").getSqlSegment();
        String right = wrapper().likeRight(UserEntity::getUserName, "bo").getSqlSegment();

        assertThat(full).contains("t.user_name LIKE #{").doesNotContain("CONCAT");
        assertThat(left).contains("LIKE CONCAT('%',#{").doesNotContain(",'%')");
        assertThat(right).contains("LIKE CONCAT(#{").contains(",'%')");
    }

    @Test
    @DisplayName("between 与 notBetween 带别名")
    void betweenWithAlias() {
        assertThat(wrapper().between(true, "u", UserEntity::getAge, 1, 9).getSqlSegment())
                .contains("u.age BETWEEN");
        assertThat(wrapper().notBetween(true, "u", UserEntity::getAge, 1, 9).getSqlSegment())
                .contains("u.age NOT BETWEEN");
    }

    @Test
    @DisplayName("lambda 版 inSql / notInSql 输出子查询原文")
    void inSqlWithLambda() {
        assertThat(wrapper().inSql(UserEntity::getId, "select id from t_dept").getSqlSegment())
                .contains("t.id IN(select id from t_dept)");
        assertThat(wrapper().notInSql(UserEntity::getId, "select id from t_dept").getSqlSegment())
                .contains("t.id NOT IN(select id from t_dept)");
    }

    @Test
    @DisplayName("lambda 版 in / notIn 支持集合与可变参数")
    void inAndNotIn() {
        assertThat(wrapper().in(UserEntity::getAge, java.util.List.of(1, 2)).getSqlSegment())
                .contains("t.age IN(");
        assertThat(wrapper().notIn(UserEntity::getAge, 1, 2).getSqlSegment())
                .contains("t.age NOT IN(");
        assertThat(wrapper().isNull(UserEntity::getUserName).getSqlSegment())
                .contains("t.user_name").contains("IS NULL");
        assertThat(wrapper().isNotNull(UserEntity::getUserName).getSqlSegment())
                .contains("t.user_name").contains("IS NOT NULL");
    }

    @Test
    @DisplayName("allEq 的 null2IsNull=true 把空值转成 IS NULL")
    void allEqWithNull2IsNull() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getUserName, "bob");
        params.put(UserEntity::getAge, null);

        String sql = wrapper().allEq(params, true).getSqlSegment();
        assertThat(sql).contains("t.user_name=#{").contains("t.age").contains("IS NULL");
    }

    @Test
    @DisplayName("allEq 的 null2IsNull=false 直接跳过空值")
    void allEqSkippingNull() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getUserName, "bob");
        params.put(UserEntity::getAge, null);

        String sql = wrapper().allEq(params, false).getSqlSegment();
        assertThat(sql).contains("t.user_name=#{").doesNotContain("IS NULL");
    }

    @Test
    @DisplayName("allEq 带过滤器时只保留谓词通过的键")
    void allEqWithFilter() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getUserName, "bob");
        params.put(UserEntity::getAge, 18);

        BiPredicate<SFunction<UserEntity, ?>, Object> onlyAge = (column, value) -> value instanceof Integer;
        String sql = wrapper().allEq(onlyAge, params, true).getSqlSegment();
        assertThat(sql).contains("t.age=").doesNotContain("t.user_name=");
    }

    @Test
    @DisplayName("空 map 与关闭状态都不产生条件")
    void allEqNoop() {
        Map<SFunction<UserEntity, ?>, Object> empty = Map.of();
        Map<SFunction<UserEntity, ?>, Object> withAge = Map.of(UserEntity::getAge, 1);

        // 无条件是仍会输出 SELECT ... FROM ...，因此断言「不产生 WHERE」。
        assertThat(wrapper().allEq(true, empty, true).getSqlSegment()).doesNotContain("WHERE");
        assertThat(wrapper().allEq(true, empty, false).getSqlSegment()).doesNotContain("WHERE");
        assertThat(wrapper().allEq(false, withAge, true).getSqlSegment()).doesNotContain("WHERE");
    }

    @Test
    @DisplayName("多列 groupBy 与 orderBy 逐个渲染")
    void groupAndOrderMultipleColumns() {
        String group = wrapper().groupBy(UserEntity::getUserName, UserEntity::getAge).getSqlSegment();
        assertThat(group).contains("GROUP BY t.user_name,t.age");

        String order = wrapper().orderBy(true, true, UserEntity::getUserName, UserEntity::getAge).getSqlSegment();
        assertThat(order).contains("ORDER BY t.user_name").contains("t.age").contains("ASC");

        assertThat(wrapper().orderBy(true, false, UserEntity::getAge).getSqlSegment())
                .contains("ORDER BY t.age").contains("DESC");
    }

    @Test
    @DisplayName("条件为 false 时所有别名重载都不产出条件片段")
    void conditionFalseProducesNothing() {
        assertThat(wrapper()
                .eq(false, "u", UserEntity::getAge, 1)
                .ne(false, "u", UserEntity::getAge, 1)
                .gt(false, "u", UserEntity::getAge, 1)
                .like(false, "u", UserEntity::getUserName, "bo")
                .between(false, "u", UserEntity::getAge, 1, 9)
                .getSqlSegment()).doesNotContain("WHERE");
    }
}
