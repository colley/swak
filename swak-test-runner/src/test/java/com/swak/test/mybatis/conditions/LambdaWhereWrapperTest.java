package com.swak.test.mybatis.conditions;

import com.swak.jdbc.common.ConfigProperties;
import com.swak.jdbc.conditions.WhereWrapper;
import com.swak.jdbc.conditions.query.LambdaQueryWrapper;
import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.jdbc.enums.PrefixEnum;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.enums.SqlLikeMode;
import com.swak.jdbc.metadata.SFunction;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link WhereWrapper} 的条件装配行为。
 * <p>
 * {@code WhereWrapper} 是 lambda 风格条件的实际实现：公开 API 一律把 alias 透传进来
 * （允许为 null，此时回落到表前缀），所以这里既覆盖公开重载，也用 {@link ExposedWrapper}
 * 走一遍 protected 的「无别名」重载与表前缀矩阵，避免这些分支长期无人验证。
 */
@DisplayName("WhereWrapper 条件装配")
class LambdaWhereWrapperTest {

    @AfterEach
    void restoreAlias() {
        ConfigProperties.tableAlias = "t";
    }

    private static final SFunction<UserEntity, ?>[] EMPTY_COLUMNS = new SFunction[0];

    private static LambdaQueryWrapper<UserEntity> lambda() {
        return new QueryWrapper<>(UserEntity.class).lambda();
    }

    @Test
    @DisplayName("allEq 对 null 值按 null2IsNull 决定是否补 isNull")
    void allEqNullValue() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getAge, 18);
        params.put(UserEntity::getId, null);

        assertThat(lambda().allEq(params, true).getSqlSegment())
                .contains("t.age=#{tage}")
                .contains("t.id  IS NULL");

        assertThat(lambda().allEq(params, false).getSqlSegment())
                .contains("t.age=#{tage}")
                .doesNotContain("IS NULL");
    }

    @Test
    @DisplayName("allEq 过滤谓词与空 map / condition=false 都不产生条件")
    void allEqWithFilterAndEdges() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getAge, 18);
        params.put(UserEntity::getId, null);

        assertThat(lambda().allEq((k, v) -> v != null, params, false).getSqlSegment())
                .contains("t.age=#{tage}")
                .doesNotContain("IS NULL");

        assertThat(lambda().allEq(Collections.emptyMap(), true).getSqlSegment()).doesNotContain("WHERE");
        assertThat(lambda().allEq(false, params, true).getSqlSegment()).doesNotContain("WHERE");
    }

    @Test
    @DisplayName("allEqStr 的字符串列版本同样处理 null 与过滤")
    void allEqStr() {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("age", 18);
        params.put("id", null);

        QueryWrapper<UserEntity> wrapper = new QueryWrapper<>(UserEntity.class);
        assertThat(wrapper.allEqStr(params, true).getSqlSegment())
                .contains("t.age=#{tage}")
                .contains("t.id  IS NULL");

        QueryWrapper<UserEntity> filtered = new QueryWrapper<>(UserEntity.class);
        assertThat(filtered.allEqStr((k, v) -> v != null, params, false).getSqlSegment())
                .contains("t.age=#{tage}")
                .doesNotContain("IS NULL");

        assertThat(new QueryWrapper<>(UserEntity.class).allEqStr(Collections.emptyMap(), true).getSqlSegment())
                .doesNotContain("WHERE");
    }

    @Test
    @DisplayName("显式别名作用于比较、like、between 与 inSql")
    void aliasOverloads() {
        LambdaQueryWrapper<UserEntity> wrapper = lambda()
                .eq("u", UserEntity::getAge, 1)
                .ne("u", UserEntity::getAge, 2)
                .gt("u", UserEntity::getAge, 3)
                .ge("u", UserEntity::getAge, 4)
                .lt("u", UserEntity::getAge, 5)
                .le("u", UserEntity::getAge, 6)
                .like("u", UserEntity::getUserName, "bo")
                .notLike("u", UserEntity::getUserName, "bo")
                .likeLeft("u", UserEntity::getUserName, "bo")
                .notLikeLeft("u", UserEntity::getUserName, "bo")
                .likeRight("u", UserEntity::getUserName, "bo")
                .notLikeRight("u", UserEntity::getUserName, "bo")
                .between(true, "u", UserEntity::getAge, 1, 9)
                .notBetween(true, "u", UserEntity::getAge, 1, 9)
                .inSql(UserEntity::getAge, "select 1")
                .notInSql(UserEntity::getAge, "select 2");

        String sql = wrapper.getSqlSegment();
        assertThat(sql).contains("u.age=#{uage}")
                .contains("u.age<>#{")
                .contains("u.age>#{")
                .contains("u.age>=#{")
                .contains("u.age<#{")
                .contains("u.age<=#{")
                .contains("u.user_name LIKE #{")
                .contains("u.user_name NOT LIKE #{")
                .contains("u.user_name LIKE CONCAT('%',#{")
                .contains("u.user_name NOT LIKE CONCAT('%',#{")
                .contains("u.user_name LIKE CONCAT(#{")
                .contains("u.user_name NOT LIKE CONCAT(#{")
                .contains("u.age BETWEEN #{")
                .contains("u.age NOT BETWEEN #{")
                .contains("t.age IN(select 1)")
                .contains("t.age NOT IN(select 2)");
    }

    @Test
    @DisplayName("in/notIn 的数组重载与集合重载等价")
    void inArrayOverload() {
        assertThat(lambda().in(true, UserEntity::getAge, 1, 2).getSqlSegment())
                .contains("t.age IN(#{tage},#{tage2})");
        assertThat(lambda().notIn(true, UserEntity::getAge, 1, 2).getSqlSegment())
                .contains("t.age NOT IN(#{tage},#{tage2})");
        assertThat(lambda().in(true, UserEntity::getAge, java.util.Arrays.asList(1, 2)).getSqlSegment())
                .contains("t.age IN(#{tage},#{tage2})");
        assertThat(lambda().notIn(true, UserEntity::getAge, java.util.Arrays.asList(1, 2)).getSqlSegment())
                .contains("t.age NOT IN(#{tage},#{tage2})");
    }

    @Test
    @DisplayName("isNull / isNotNull 按 lambda 字段渲染")
    void nullChecks() {
        assertThat(lambda().isNull(UserEntity::getAge).isNotNull(UserEntity::getUserName).getSqlSegment())
                .contains("t.age  IS NULL")
                .contains("t.user_name  IS NOT NULL");
    }

    @Test
    @DisplayName("groupBy / orderBy 支持单列、多列，空数组不入 SQL")
    void groupAndOrder() {
        assertThat(lambda().groupBy(UserEntity::getAge).getSqlSegment()).contains("GROUP BY t.age");
        assertThat(lambda().groupBy(UserEntity::getAge, UserEntity::getUserName).getSqlSegment())
                .contains("GROUP BY t.age,t.user_name");
        assertThat(lambda().orderBy(true, true, UserEntity::getAge, UserEntity::getUserName).getSqlSegment())
                .contains("ORDER BY t.age  ASC,t.user_name  ASC");
        assertThat(lambda().orderBy(true, false, UserEntity::getAge).getSqlSegment()).contains("ORDER BY t.age  DESC");

        assertThat(lambda().groupBy(EMPTY_COLUMNS).getSqlSegment()).doesNotContain("GROUP BY");
        assertThat(lambda().orderBy(true, true, EMPTY_COLUMNS).getSqlSegment()).doesNotContain("ORDER BY");
        assertThat(lambda().groupBy(false, UserEntity::getAge).getSqlSegment()).doesNotContain("GROUP BY");
        assertThat(lambda().orderBy(false, true, UserEntity::getAge).getSqlSegment()).doesNotContain("ORDER BY");

        // 字符串列版本同样要尊重 condition，否则关闭排序还会拼出 ORDER BY。
        assertThat(new QueryWrapper<>(UserEntity.class).groupBy(false, "age").getSqlSegment())
                .doesNotContain("GROUP BY");
        assertThat(new QueryWrapper<>(UserEntity.class).orderBy(false, true, "age").getSqlSegment())
                .doesNotContain("ORDER BY");
    }

    @Test
    @DisplayName("表别名为空时不加前缀，避免生成 .age 这样的非法列名")
    void blankTableAlias() {
        ConfigProperties.tableAlias = "";
        String sql = lambda().eq(UserEntity::getAge, 18).like(UserEntity::getUserName, "bo").getSqlSegment();

        assertThat(sql).contains("age=#{").contains("user_name LIKE #{");
        assertThat(sql).doesNotContain("t.age").doesNotContain(" .age");
    }

    @Test
    @DisplayName("ON 比较重载在非 join 上下文按 CD_SECOND 取前缀")
    void onCompareOutsideJoin() {
        String sql = new QueryWrapper<>(UserEntity.class)
                .eq("t", UserEntity::getAge, "d", DeptEntity::getId)
                .getSqlSegment();

        assertThat(sql).contains("t.age = d.id");

        String sameTable = new QueryWrapper<>(UserEntity.class)
                .eq(UserEntity::getAge, UserEntity::getId)
                .getSqlSegment();
        assertThat(sameTable).contains("age = ").contains("id");
    }

    @Test
    @DisplayName("自连表命中 isJoin 分支，左右两侧都取关联表前缀")
    void selfJoin() {
        String sql = new QueryWrapper<>(UserEntity.class)
                .leftJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, DeptEntity::getId))
                .getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept t1").contains("ON (").contains("id = ");
    }

    @Test
    @DisplayName("字符串列版本的 notLikeLeft 与 lambda 版本结果一致")
    void stringNotLikeLeft() {
        assertThat(new QueryWrapper<>(UserEntity.class).notLikeLeft("user_name", "bo").getSqlSegment())
                .contains("user_name NOT LIKE CONCAT('%',#{user_name})");
        assertThat(lambda().notLikeLeft(UserEntity::getUserName, "bo").getSqlSegment())
                .contains("t.user_name NOT LIKE CONCAT('%',#{tuser_name})");
    }

    @Test
    @DisplayName("func 按条件决定是否执行自定义条件块")
    void funcBlock() {
        String applied = lambda().func(true, w -> w.eq(UserEntity::getAge, 18)).getSqlSegment();
        assertThat(applied).contains("t.age=#{tage}");

        assertThat(lambda().func(false, w -> w.eq(UserEntity::getAge, 18)).getSqlSegment())
                .doesNotContain("WHERE");
    }

    @Test
    @DisplayName("comment 与 first 落到 wrapper 的 SQL 前后缀")
    void commentAndFirst() {
        LambdaQueryWrapper<UserEntity> wrapper = lambda().comment(true, "/* trace */").first(true, "/*+ index(t) */");
        assertThat(wrapper.getSqlFirst()).contains("index(t)");

        assertThat(lambda().comment(false, "/* trace */").comment(true, "c").getSqlSegment()).doesNotContain("/* trace */");
        assertThat(lambda().first(false, "/*+ x */").getSqlFirst()).isEmpty();
    }

    @Test
    @DisplayName("allEq 过滤器放行 null 值时按 null2IsNull 补 isNull")
    void allEqFilterKeepsNull() {
        Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
        params.put(UserEntity::getId, null);

        assertThat(lambda().allEq((k, v) -> true, params, true).getSqlSegment()).contains("t.id  IS NULL");
        assertThat(lambda().allEq((k, v) -> true, params, false).getSqlSegment()).doesNotContain("IS NULL");

        Map<String, Object> strParams = new LinkedHashMap<>();
        strParams.put("id", null);
        assertThat(new QueryWrapper<>(UserEntity.class).allEqStr((k, v) -> true, strParams, true).getSqlSegment())
                .contains("t.id  IS NULL");
        assertThat(new QueryWrapper<>(UserEntity.class).allEqStr((k, v) -> true, strParams, false).getSqlSegment())
                .doesNotContain("IS NULL");
    }

    /**
     * 暴露 protected 重载，覆盖公开 API 走不到的别名/前缀组合。
     */
    static class ExposedWrapper extends LambdaQueryWrapper<UserEntity> {

        ExposedWrapper() {
            super(UserEntity.class);
        }

        String eqWithoutAlias(SFunction<UserEntity, ?> column, Object value) {
            return addCondition(true, column, SqlKeyword.EQ, value).getSqlSegment();
        }

        String likeWithoutAlias(SFunction<UserEntity, ?> column, Object value, SqlLikeMode mode) {
            return likeValue(true, SqlKeyword.LIKE, column, value, mode).getSqlSegment();
        }

        String columnWithAlias(String alias) {
            SFunction<UserEntity, ?> age = UserEntity::getAge;
            return columnToString(getIndex().getValue(), alias, age, false, PrefixEnum.CD_FIRST);
        }

        String columnWithNullPrefix(String alias) {
            SFunction<UserEntity, ?> age = UserEntity::getAge;
            return columnToString(getIndex().getValue(), alias, age, false, null);
        }

        String columnsWithPrefix(PrefixEnum prefix, String alias) {
            SFunction<UserEntity, ?> age = UserEntity::getAge;
            SFunction<UserEntity, ?> id = UserEntity::getId;
            return columnsToString(getIndex().getValue(), prefix, alias, age, id);
        }

        <R, S> String onCompare(String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> right) {
            return eq(true, alias, column, rightAlias, right).getSqlSegment();
        }

        void markJoinTable(boolean on, boolean main) {
            isOn.setValue(on);
            isMain.setValue(main);
        }

        void clearConditions() {
            clear();
        }
    }

    @Test
    @DisplayName("protected 无别名重载按默认表前缀拼装")
    void protectedOverloadsWithoutAlias() {
        ExposedWrapper wrapper = new ExposedWrapper();
        assertThat(wrapper.eqWithoutAlias(UserEntity::getAge, 18)).contains("t.age=#{tage}");
        assertThat(wrapper.likeWithoutAlias(UserEntity::getUserName, "bo", SqlLikeMode.DEFAULT))
                .contains("LIKE");
        assertThat(wrapper.likeWithoutAlias(UserEntity::getUserName, "bo", SqlLikeMode.RIGHT))
                .contains("LIKE CONCAT(");

        assertThat(wrapper.columnWithAlias("u")).isEqualTo("u.age");
        assertThat(wrapper.columnWithNullPrefix(null)).isEqualTo("t.age");
        assertThat(wrapper.columnsWithPrefix(PrefixEnum.CD_FIRST, null)).isEqualTo("t.age,t.id");
        assertThat(wrapper.columnsWithPrefix(PrefixEnum.CD_FIRST, "u")).isEqualTo("u.age,u.id");
    }

    @Test
    @DisplayName("isOn / isMain 四种组合各自取到合法前缀")
    void prefixMatrix() {
        ExposedWrapper wrapper = new ExposedWrapper();
        assertThat(wrapper.onCompare("t", UserEntity::getAge, "d", DeptEntity::getId)).contains("t.age = d.id");

        wrapper.markJoinTable(false, false);
        wrapper.clearConditions();
        assertThat(wrapper.onCompare("t", UserEntity::getAge, "d", DeptEntity::getId)).contains("t.age = d.id");

        wrapper.clearConditions();
        assertThat(wrapper.onCompare(null, UserEntity::getAge, "d", DeptEntity::getId)).contains("t.age = d.id");

        wrapper.markJoinTable(true, false);
        wrapper.clearConditions();
        assertThat(wrapper.onCompare(null, UserEntity::getAge, null, UserEntity::getId)).contains(" = ");
    }
}
