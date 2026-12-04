package com.swak.test.mybatis.conditions;

import com.swak.jdbc.conditions.OnCompare;
import com.swak.jdbc.metadata.SFunction;
import com.swak.jdbc.toolkit.LambdaUtils;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link OnCompare} 的 6 个操作各有 7 个默认重载，全部转发到同一个 5 参抽象方法。
 * <p>用一个记录器把转发结果抓下来，逐条校验「补了哪些默认值」——
 * 这类 codegen 式重载很容易把别名、条件位传错，而编译期发现不了。</p>
 */
@DisplayName("ON 条件重载转发")
class OnCompareDelegationTest {

    private static final SFunction<UserEntity, ?> LEFT = UserEntity::getId;
    private static final SFunction<DeptEntity, ?> RIGHT = DeptEntity::getId;

    @Test
    @DisplayName("eq：七个重载全部补默认值后转发")
    void eq() {
        Recorder r = new Recorder();

        r.eq(LEFT, RIGHT);
        r.eq("a", LEFT, RIGHT);
        r.eq(LEFT, "b", RIGHT);
        r.eq("a", LEFT, "b", RIGHT);
        r.eq(false, LEFT, RIGHT);
        r.eq(false, "a", LEFT, RIGHT);
        r.eq(false, LEFT, "b", RIGHT);

        assertThat(r.calls).containsExactly(
                "eq(true,null,id,null,id)",
                "eq(true,a,id,null,id)",
                "eq(true,null,id,b,id)",
                "eq(true,a,id,b,id)",
                "eq(false,null,id,null,id)",
                "eq(false,a,id,null,id)",
                "eq(false,null,id,b,id)");
    }

    @Test
    @DisplayName("ne：七个重载全部补默认值后转发")
    void ne() {
        Recorder r = new Recorder();

        r.ne(LEFT, RIGHT);
        r.ne("a", LEFT, RIGHT);
        r.ne(LEFT, "b", RIGHT);
        r.ne("a", LEFT, "b", RIGHT);
        r.ne(false, LEFT, RIGHT);
        r.ne(false, "a", LEFT, RIGHT);
        r.ne(false, LEFT, "b", RIGHT);

        assertThat(r.calls).containsExactly(
                "ne(true,null,id,null,id)",
                "ne(true,a,id,null,id)",
                "ne(true,null,id,b,id)",
                "ne(true,a,id,b,id)",
                "ne(false,null,id,null,id)",
                "ne(false,a,id,null,id)",
                "ne(false,null,id,b,id)");
    }

    @Test
    @DisplayName("gt / ge / lt / le 的重载转发与 eq 完全同构")
    void compare() {
        for (String op : List.of("gt", "ge", "lt", "le")) {
            Recorder r = new Recorder();
            switch (op) {
                case "gt" -> {
                    r.gt(LEFT, RIGHT);
                    r.gt("a", LEFT, RIGHT);
                    r.gt(LEFT, "b", RIGHT);
                    r.gt("a", LEFT, "b", RIGHT);
                    r.gt(false, LEFT, RIGHT);
                    r.gt(false, "a", LEFT, RIGHT);
                    r.gt(false, LEFT, "b", RIGHT);
                }
                case "ge" -> {
                    r.ge(LEFT, RIGHT);
                    r.ge("a", LEFT, RIGHT);
                    r.ge(LEFT, "b", RIGHT);
                    r.ge("a", LEFT, "b", RIGHT);
                    r.ge(false, LEFT, RIGHT);
                    r.ge(false, "a", LEFT, RIGHT);
                    r.ge(false, LEFT, "b", RIGHT);
                }
                case "lt" -> {
                    r.lt(LEFT, RIGHT);
                    r.lt("a", LEFT, RIGHT);
                    r.lt(LEFT, "b", RIGHT);
                    r.lt("a", LEFT, "b", RIGHT);
                    r.lt(false, LEFT, RIGHT);
                    r.lt(false, "a", LEFT, RIGHT);
                    r.lt(false, LEFT, "b", RIGHT);
                }
                default -> {
                    r.le(LEFT, RIGHT);
                    r.le("a", LEFT, RIGHT);
                    r.le(LEFT, "b", RIGHT);
                    r.le("a", LEFT, "b", RIGHT);
                    r.le(false, LEFT, RIGHT);
                    r.le(false, "a", LEFT, RIGHT);
                    r.le(false, LEFT, "b", RIGHT);
                }
            }

            assertThat(r.calls).as(op).containsExactly(
                    op + "(true,null,id,null,id)",
                    op + "(true,a,id,null,id)",
                    op + "(true,null,id,b,id)",
                    op + "(true,a,id,b,id)",
                    op + "(false,null,id,null,id)",
                    op + "(false,a,id,null,id)",
                    op + "(false,null,id,b,id)");
        }
    }

    @Test
    @DisplayName("条件为 false 时调用方仍可拿到自身，便于链式继续")
    void returnsSelf() {
        Recorder r = new Recorder();
        assertThat(r.eq(false, LEFT, RIGHT)).isSameAs(r);
        assertThat(r.le(false, LEFT, RIGHT)).isSameAs(r);
    }

    @Test
    @DisplayName("LambdaUtils 能解析出属性名（重载转发依赖它定位列）")
    void resolveNames() {
        assertThat(LambdaUtils.getName(LEFT)).isEqualTo("id");
        assertThat(LambdaUtils.getEntityClass(LEFT)).isEqualTo(UserEntity.class);
    }

    /**
     * 只记录 5 参抽象方法的实现，默认重载由接口提供。
     */
    static class Recorder implements OnCompare<Recorder> {

        final List<String> calls = new ArrayList<>();

        @Override
        public <R, S> Recorder eq(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("eq", condition, alias, column, rightAlias, val);
        }

        @Override
        public <R, S> Recorder ne(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("ne", condition, alias, column, rightAlias, val);
        }

        @Override
        public <R, S> Recorder gt(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("gt", condition, alias, column, rightAlias, val);
        }

        @Override
        public <R, S> Recorder ge(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("ge", condition, alias, column, rightAlias, val);
        }

        @Override
        public <R, S> Recorder lt(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("lt", condition, alias, column, rightAlias, val);
        }

        @Override
        public <R, S> Recorder le(boolean condition, String alias, SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            return record("le", condition, alias, column, rightAlias, val);
        }

        private <R, S> Recorder record(String op, boolean condition, String alias,
                                       SFunction<R, ?> column, String rightAlias, SFunction<S, ?> val) {
            calls.add(op + "(" + condition + "," + alias + "," + LambdaUtils.getName(column)
                    + "," + rightAlias + "," + LambdaUtils.getName(val) + ")");
            return this;
        }
    }
}
