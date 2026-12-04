package com.swak.test.mybatis.conditions;

import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 连表重载的 SQL 回归：别名、ON 多条件、扩展条件与二级连表。
 */
@DisplayName("连表重载")
class JoinOverloadSqlTest {

    private static QueryWrapper<UserEntity> wrapper() {
        return new QueryWrapper<>(UserEntity.class);
    }

    @Test
    @DisplayName("默认连表：主表默认别名 t，关联表自动补 t1")
    void leftJoinDefaultAlias() {
        String sql = wrapper().leftJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId).getSqlSegment();

        assertThat(sql).contains("FROM t_user t")
                .contains("LEFT JOIN  t_dept t1 ON (t1.id = t.id)");
    }

    @Test
    @DisplayName("关联表显式别名")
    void leftJoinWithAlias() {
        String sql = wrapper().leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId).getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = t.id)");
    }

    @Test
    @DisplayName("右侧条件单独指定别名")
    void leftJoinWithRightAlias() {
        String sql = wrapper().leftJoin(DeptEntity.class, DeptEntity::getId, "u", UserEntity::getId).getSqlSegment();

        assertThat(sql).contains("ON (t1.id = u.id)");
    }

    @Test
    @DisplayName("左右两侧都指定别名")
    void leftJoinWithBothAlias() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, "d", DeptEntity::getId, "u", UserEntity::getId)
                .getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = u.id)");
    }

    @Test
    @DisplayName("Lambda 函数式 ON 条件")
    void leftJoinWithFunctionCondition() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId))
                .getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept t1 ON (t1.id = t.id)");
    }

    @Test
    @DisplayName("ON 上可以串联多个比较运算")
    void leftJoinWithMultipleOnConditions() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, (on, ext) -> {
                    on.eq(DeptEntity::getId, UserEntity::getId);
                    on.ne(DeptEntity::getDeptName, "x");
                    on.gt(DeptEntity::getId, UserEntity::getId);
                    on.ge(DeptEntity::getId, UserEntity::getId);
                    on.lt(DeptEntity::getId, UserEntity::getId);
                    on.le(DeptEntity::getId, UserEntity::getId);
                    ext.eq(UserEntity::getAge, 18);
                })
                .getSqlSegment();

        assertThat(sql).contains("ON (t1.id = t.id")
                .contains("t1.dept_name<>#{t1dept_name}")
                .contains("t1.id > t.id")
                .contains("t1.id >= t.id")
                .contains("t1.id < t.id")
                .contains("t1.id <= t.id")
                // ext 作用于主 wrapper，落到 WHERE 而不是 ON。
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("扩展条件追加到主 wrapper")
    void leftJoinWithExtCondition() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId,
                        ext -> ext.eq(UserEntity::getAge, 18))
                .getSqlSegment();

        assertThat(sql).contains("ON (t1.id = t.id)").contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("连续两次连表生成两个 ON 片段")
    void multipleJoins() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, "d1", DeptEntity::getId, UserEntity::getId)
                .leftJoin(DeptEntity.class, "d2", DeptEntity::getId, UserEntity::getId)
                .getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept d1 ON (d1.id = t.id)")
                .contains("LEFT JOIN  t_dept d2 ON (d2.id = t.id)");
    }

    @Test
    @DisplayName("right / inner / full join 使用各自关键字")
    void joinKeywords() {
        assertThat(wrapper().rightJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId).getSqlSegment())
                .contains("RIGHT JOIN  t_dept t1");
        assertThat(wrapper().innerJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId).getSqlSegment())
                .contains("INNER JOIN  t_dept t1");
        assertThat(wrapper().fullJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId).getSqlSegment())
                .contains("FULL JOIN  t_dept t1");
        assertThat(wrapper().join(SqlKeyword.LEFT_JOIN, DeptEntity.class,
                DeptEntity::getId, UserEntity::getId).getSqlSegment())
                .contains("LEFT JOIN  t_dept t1");
    }

    @Test
    @DisplayName("连表后 where 条件仍拼在最后")
    void joinThenWhere() {
        String sql = wrapper()
                .leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId)
                .eq(UserEntity::getAge, 18)
                .getSqlSegment();

        assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }
}
