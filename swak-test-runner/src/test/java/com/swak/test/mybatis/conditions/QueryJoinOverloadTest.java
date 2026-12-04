package com.swak.test.mybatis.conditions;

import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.function.Consumer;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code leftJoin / rightJoin / innerJoin / fullJoin} 每个都有 9~10 个重载，
 * 全部最终收敛到同一个 4 参 {@code join(...)}。
 * <p>{@link JoinOverloadSqlTest} 已覆盖「两列直连 + 显式别名」的主干，
 * 这里补剩下的函数式 ON、扩展条件与 alias 组合，确认每个重载都没有把参数接反。</p>
 */
@DisplayName("连表重载（函数式 / 扩展条件）")
class QueryJoinOverloadTest {

    private static String sql(Consumer<QueryWrapper<UserEntity>> action) {
        QueryWrapper<UserEntity> wrapper = new QueryWrapper<>(UserEntity.class);
        action.accept(wrapper);
        return wrapper.getSqlSegment();
    }

    @Test
    @DisplayName("left join：函数式 ON、别名 + 函数式、别名 + 扩展条件、别名 + 双参回调")
    void leftJoinVariants() {
        assertThat(sql(w -> w.leftJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("LEFT JOIN  t_dept t1 ON (t1.id = t.id)");

        assertThat(sql(w -> w.leftJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("LEFT JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("LEFT JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");

        assertThat(sql(w -> w.leftJoin(DeptEntity.class, "d", (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("right join：同一组重载")
    void rightJoinVariants() {
        assertThat(sql(w -> w.rightJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("RIGHT JOIN  t_dept t1 ON (t1.id = t.id)");

        assertThat(sql(w -> w.rightJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("RIGHT JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.rightJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("RIGHT JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");

        assertThat(sql(w -> w.rightJoin(DeptEntity.class, "d", (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("RIGHT JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("inner join：同一组重载，含「别名 + 两列」快捷重载")
    void innerJoinVariants() {
        assertThat(sql(w -> w.innerJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("INNER JOIN  t_dept t1 ON (t1.id = t.id)");

        assertThat(sql(w -> w.innerJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("INNER JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.innerJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId)))
                .contains("INNER JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.innerJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("INNER JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");

        assertThat(sql(w -> w.innerJoin(DeptEntity.class, "d", (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("INNER JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("full join：同一组重载")
    void fullJoinVariants() {
        assertThat(sql(w -> w.fullJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("FULL JOIN  t_dept t1 ON (t1.id = t.id)");

        assertThat(sql(w -> w.fullJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("FULL JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.fullJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId)))
                .contains("FULL JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.fullJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("FULL JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");

        assertThat(sql(w -> w.fullJoin(DeptEntity.class, "d", (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("FULL JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("自定义关键字 join：右侧别名、别名 + 函数式、别名 + 扩展、双参回调")
    void customJoinVariants() {
        assertThat(sql(w -> w.join(SqlKeyword.LEFT_JOIN, DeptEntity.class,
                DeptEntity::getId, "u", UserEntity::getId)))
                .contains("LEFT JOIN  t_dept t1 ON (t1.id = u.id)");

        assertThat(sql(w -> w.join(SqlKeyword.LEFT_JOIN, DeptEntity.class, "d",
                on -> on.eq(DeptEntity::getId, UserEntity::getId))))
                .contains("LEFT JOIN  t_dept d ON (d.id = t.id)");

        assertThat(sql(w -> w.join(SqlKeyword.LEFT_JOIN, DeptEntity.class, "d",
                DeptEntity::getId, "u", UserEntity::getId)))
                .contains("LEFT JOIN  t_dept d ON (d.id = u.id)");

        assertThat(sql(w -> w.join(SqlKeyword.LEFT_JOIN, DeptEntity.class, "d",
                DeptEntity::getId, UserEntity::getId, ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("LEFT JOIN  t_dept d ON (d.id = t.id)")
                .contains("WHERE (t.age=#{tage})");

        assertThat(sql(w -> w.join(SqlKeyword.INNER_JOIN, DeptEntity.class, (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("INNER JOIN  t_dept t1 ON (t1.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
    }

    @Test
    @DisplayName("right / inner / full 的其余重载：右侧别名、扩展条件、双参回调")
    void remainingVariants() {
        assertThat(sql(w -> w.rightJoin(DeptEntity.class, DeptEntity::getId, "u", UserEntity::getId)))
                .contains("RIGHT JOIN  t_dept t1 ON (t1.id = u.id)");
        assertThat(sql(w -> w.rightJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("RIGHT JOIN  t_dept t1")
                .contains("WHERE (t.age=#{tage})");
        assertThat(sql(w -> w.rightJoin(DeptEntity.class, (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("RIGHT JOIN  t_dept t1 ON (t1.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
        assertThat(sql(w -> w.rightJoin(DeptEntity.class, "d", DeptEntity::getId, "u", UserEntity::getId)))
                .contains("RIGHT JOIN  t_dept d ON (d.id = u.id)");

        assertThat(sql(w -> w.innerJoin(DeptEntity.class, DeptEntity::getId, "u", UserEntity::getId)))
                .contains("INNER JOIN  t_dept t1 ON (t1.id = u.id)");
        assertThat(sql(w -> w.innerJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("INNER JOIN  t_dept t1")
                .contains("WHERE (t.age=#{tage})");
        assertThat(sql(w -> w.innerJoin(DeptEntity.class, (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("INNER JOIN  t_dept t1 ON (t1.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
        // innerJoin 没有「别名 + 右侧别名」这个重载，用不带别名的版本验证右侧别名
        assertThat(sql(w -> w.innerJoin(DeptEntity.class, DeptEntity::getId, "u", UserEntity::getId)))
                .contains("INNER JOIN  t_dept t1 ON (t1.id = u.id)");

        assertThat(sql(w -> w.fullJoin(DeptEntity.class, DeptEntity::getId, "u", UserEntity::getId)))
                .contains("FULL JOIN  t_dept t1 ON (t1.id = u.id)");
        assertThat(sql(w -> w.fullJoin(DeptEntity.class, DeptEntity::getId, UserEntity::getId,
                ext -> ext.eq(UserEntity::getAge, 18))))
                .contains("FULL JOIN  t_dept t1")
                .contains("WHERE (t.age=#{tage})");
        assertThat(sql(w -> w.fullJoin(DeptEntity.class, (on, ext) -> {
            on.eq(DeptEntity::getId, UserEntity::getId);
            ext.eq(UserEntity::getAge, 18);
        })))
                .contains("FULL JOIN  t_dept t1 ON (t1.id = t.id)")
                .contains("WHERE (t.age=#{tage})");
        assertThat(sql(w -> w.fullJoin(DeptEntity.class, "d", DeptEntity::getId, "u", UserEntity::getId)))
                .contains("FULL JOIN  t_dept d ON (d.id = u.id)");
    }

    @Test
    @DisplayName("自连表：第二个 join 的右侧取兄弟表别名")
    void selfJoin() {
        String sql = sql(w -> w
                .leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId)
                .leftJoin(DeptEntity.class, "d2", DeptEntity::getId, DeptEntity::getId));

        assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = t.id)")
                // 两侧同为 t_dept 时，右侧按「同类兄弟表」解析成第一个连表别名
                .contains("LEFT JOIN  t_dept d2 ON (d2.id = d.id)");
    }

    @Test
    @DisplayName("二级连表：第二个 join 引用第一个 join 出来的表")
    void nestedJoin() {
        String sql = sql(w -> w
                .leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId)
                .leftJoin(DeptEntity.class, "d2", DeptEntity::getId, "d", DeptEntity::getId));

        assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = t.id)")
                .contains("LEFT JOIN  t_dept d2 ON (d2.id = d.id)");
    }

    @Test
    @DisplayName("字符串形式的连表关键字与条件位")
    void stringJoinConditions() {
        assertThat(sql(w -> w.leftJoin(true, "t_dept d on d.id = t.id")))
                .contains("LEFT JOIN  t_dept d on d.id = t.id");
        assertThat(sql(w -> w.rightJoin(true, "t_dept d on d.id = t.id")))
                .contains("RIGHT JOIN  t_dept d on d.id = t.id");
        assertThat(sql(w -> w.innerJoin(true, "t_dept d on d.id = t.id")))
                .contains("INNER JOIN  t_dept d on d.id = t.id");
        assertThat(sql(w -> w.fullJoin(true, "t_dept d on d.id = t.id")))
                .contains("FULL JOIN  t_dept d on d.id = t.id");

        // 条件为 false 时不拼片段
        assertThat(sql(w -> w.leftJoin(false, "t_dept d on d.id = t.id")))
                .doesNotContain("JOIN");
    }
}
