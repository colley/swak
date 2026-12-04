package com.swak.test.mybatis.conditions;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.conditions.chain.AbstractChainWrapper;
import com.swak.jdbc.conditions.chain.LambdaChainWrapper;
import com.swak.jdbc.conditions.chain.QueryChainWrapper;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.metadata.SFunction;
import com.swak.jdbc.metadata.TableList;
import com.swak.jdbc.segments.SimpleSegment;
import com.swak.jdbc.spi.SwakJdbcTemplate;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * {@link AbstractChainWrapper} 的每个方法都只是「换 wrapper 再返回自己」，
 * 但正因为是纯样板代码，漏掉委托或返回错对象（比如返回 null）时编译期发现不了。
 * <p>这里逐个方法验证：SQL 落到了底层 wrapper 上，且返回值仍是链本身。</p>
 */
@DisplayName("链式 wrapper 委托")
class ChainWrapperDelegationTest {

    private SwakJdbcTemplate template;
    private LambdaChainWrapper<UserEntity> chain;

    @BeforeEach
    void setUp() {
        template = mock(SwakJdbcTemplate.class);
        chain = new LambdaChainWrapper<>(template, UserEntity.class);
    }

    private String sql() {
        return chain.getWrapper().getSqlSegment();
    }

    @Nested
    @DisplayName("按字段名（SFunction）的条件")
    class ByFunction {

        @Test
        @DisplayName("比较运算带上显式别名时用别名做前缀")
        void compareWithAlias() {
            assertThat(chain.eq(true, "u", UserEntity::getAge, 18)).isSameAs(chain);
            chain.ne(true, "u", UserEntity::getAge, 18)
                    .gt(true, "u", UserEntity::getAge, 18)
                    .ge(true, "u", UserEntity::getAge, 18)
                    .lt(true, "u", UserEntity::getAge, 18)
                    .le(true, "u", UserEntity::getAge, 18);

            assertThat(sql()).contains("u.age=#{").contains("u.age<>#{")
                    .contains("u.age>#{").contains("u.age>=#{")
                    .contains("u.age<#{").contains("u.age<=#{");
        }

        @Test
        @DisplayName("区间与 like 全家桶（含 not 版本）都委托到底层")
        void rangeAndLike() {
            assertThat(chain.between(true, "u", UserEntity::getAge, 1, 9)).isSameAs(chain);
            chain.notBetween(true, "u", UserEntity::getAge, 1, 9)
                    .like(true, "u", UserEntity::getUserName, "bo")
                    .notLike(true, "u", UserEntity::getUserName, "bo")
                    .likeLeft(true, "u", UserEntity::getUserName, "bo")
                    .notLikeLeft(true, "u", UserEntity::getUserName, "bo")
                    .likeRight(true, "u", UserEntity::getUserName, "bo")
                    .notLikeRight(true, "u", UserEntity::getUserName, "bo");

            assertThat(sql()).contains("u.age BETWEEN").contains("u.age NOT BETWEEN")
                    .contains("u.user_name LIKE #{").contains("u.user_name NOT LIKE #{")
                    .contains("u.user_name LIKE CONCAT('%',#{")
                    .contains("u.user_name NOT LIKE CONCAT('%',#{")
                    .contains("u.user_name LIKE CONCAT(#{")
                    .contains("u.user_name NOT LIKE CONCAT(#{");
        }

        @Test
        @DisplayName("空值判断、IN 列表与子查询")
        void nullAndIn() {
            assertThat(chain.isNull(true, UserEntity::getAge)).isSameAs(chain);
            chain.isNotNull(true, UserEntity::getAge)
                    .in(true, UserEntity::getAge, List.of(1, 2))
                    .notIn(true, UserEntity::getAge, List.of(3))
                    .inSql(true, UserEntity::getAge, "select 1")
                    .notInSql(true, UserEntity::getAge, "select 2");

            assertThat(sql()).contains("t.age  IS NULL").contains("t.age  IS NOT NULL")
                    .contains("IN(#{").contains("NOT IN(#{")
                    .contains("IN(select 1)").contains("NOT IN(select 2)");
        }

        @Test
        @DisplayName("allEq 的两个重载：普通版与带过滤谓词版")
        void allEq() {
            Map<SFunction<UserEntity, ?>, Object> params = new LinkedHashMap<>();
            params.put(UserEntity::getAge, 18);
            params.put(UserEntity::getUserName, null);

            assertThat(chain.allEq(true, params, true)).isSameAs(chain);
            assertThat(sql()).contains("age=#{").contains("IS NULL");

            chain.getWrapper().clear();
            assertThat(chain.allEq(true, (k, v) -> v != null, params, true)).isSameAs(chain);
            assertThat(sql()).contains("age=#{").doesNotContain("IS NULL");
        }

        @Test
        @DisplayName("分组与排序（字段名版本）")
        void groupAndOrder() {
            assertThat(chain.groupBy(true, UserEntity::getAge)).isSameAs(chain);
            chain.orderBy(true, true, UserEntity::getAge);

            assertThat(sql()).contains("GROUP BY t.age").contains("ORDER BY t.age");
        }
    }

    @Nested
    @DisplayName("按列名（String）的条件")
    class ByColumn {

        @Test
        @DisplayName("比较、区间、like 全部按列名落片段")
        void compareAndLike() {
            assertThat(chain.gt(true, "age", 18)).isSameAs(chain);
            chain.ge(true, "age", 18)
                    .lt(true, "age", 18)
                    .le(true, "age", 18)
                    .between(true, "age", 1, 9)
                    .notBetween(true, "age", 1, 9)
                    .like(true, "user_name", "bo")
                    .notLike(true, "user_name", "bo")
                    .likeLeft(true, "user_name", "bo")
                    .notLikeLeft(true, "user_name", "bo")
                    .likeRight(true, "user_name", "bo")
                    .notLikeRight(true, "user_name", "bo");

            assertThat(sql()).contains("age>#{").contains("age>=#{")
                    .contains("age<#{").contains("age<=#{")
                    .contains("BETWEEN").contains("NOT BETWEEN")
                    .contains("user_name LIKE #{").contains("user_name NOT LIKE #{")
                    .contains("CONCAT('%',#{").contains("CONCAT(#{");
        }

        @Test
        @DisplayName("空值、IN 与子查询（列名版本）")
        void nullAndIn() {
            assertThat(chain.isNull(true, "nick")).isSameAs(chain);
            chain.isNotNull(true, "nick")
                    .in(true, "age", List.of(1))
                    .notIn(true, "age", List.of(2))
                    .inSql(true, "id", "select 1")
                    .notInSql(true, "id", "select 2");

            assertThat(sql()).contains("t.nick  IS NULL").contains("t.nick  IS NOT NULL")
                    .contains("IN(#{").contains("NOT IN(#{");
        }

        @Test
        @DisplayName("allEqStr 的两个重载")
        void allEqStr() {
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("age", 18);
            params.put("nick", null);

            assertThat(chain.allEqStr(true, params, true)).isSameAs(chain);
            assertThat(sql()).contains("age=#{").contains("IS NULL");

            chain.getWrapper().clear();
            assertThat(chain.allEqStr(true, (k, v) -> v != null, params, true)).isSameAs(chain);
            assertThat(sql()).contains("age=#{").doesNotContain("IS NULL");
        }

        @Test
        @DisplayName("分组与排序（列名版本）")
        void groupAndOrder() {
            assertThat(chain.groupBy(true, "age")).isSameAs(chain);
            chain.orderBy(true, false, "age");

            assertThat(sql()).contains("GROUP BY t.age").contains("ORDER BY t.age").contains("DESC");
        }
    }

    @Nested
    @DisplayName("链上直接写 ON 风格条件")
    class OnStyle {

        @Test
        @DisplayName("两列比较的六个操作在链上同样可写，非连表上下文按 WHERE 处理")
        void columnToColumn() {
            assertThat(chain.eq(true, "d", DeptEntity::getId, "t", UserEntity::getId)).isSameAs(chain);
            chain.ne(true, "d", DeptEntity::getId, "t", UserEntity::getId)
                    .gt(true, "d", DeptEntity::getId, "t", UserEntity::getId)
                    .ge(true, "d", DeptEntity::getId, "t", UserEntity::getId)
                    .lt(true, "d", DeptEntity::getId, "t", UserEntity::getId)
                    .le(true, "d", DeptEntity::getId, "t", UserEntity::getId);

            assertThat(sql()).contains("d.id = t.id").contains("d.id <> t.id")
                    .contains("d.id > t.id").contains("d.id >= t.id")
                    .contains("d.id < t.id").contains("d.id <= t.id");
        }

        @Test
        @DisplayName("两列比较留空别名时按各自实体类补前缀")
        void columnToColumnWithoutAlias() {
            chain.eq(true, DeptEntity::getId, UserEntity::getId);

            // 没有连表登记，两侧都回落到主表别名
            assertThat(sql()).contains("t.id = t.id");
        }
    }

    @Nested
    @DisplayName("通用片段与嵌套")
    class Fragments {

        @Test
        @DisplayName("having / func / or / apply / last / comment / first")
        void rawFragments() {
            assertThat(chain.having(true, "count(1) > {0}", 1)).isSameAs(chain);
            assertThat(chain.func(true, w -> w.eq(UserEntity::getAge, 18))).isSameAs(chain);
            assertThat(chain.or(true)).isSameAs(chain);
            assertThat(chain.apply(true, "age > {0}", 1)).isSameAs(chain);
            assertThat(chain.last(true, "limit 5")).isSameAs(chain);
            assertThat(chain.comment(true, "/* c */")).isSameAs(chain);
            assertThat(chain.first(true, "/*+ idx */")).isSameAs(chain);

            assertThat(chain.getWrapper().getSqlFirst()).contains("idx");
            assertThat(sql()).contains("HAVING").contains("age=#{")
                    .contains("age > ").contains("limit 5");
        }

        @Test
        @DisplayName("func 条件为 false 时不执行回调")
        void funcSkipped() {
            chain.func(false, w -> w.eq(UserEntity::getAge, 18));
            assertThat(sql()).doesNotContain("age=");
        }

        @Test
        @DisplayName("exists / notExists / addCondition / where 直接落片段")
        void existsAndCondition() {
            assertThat(chain.exists(true, "select 1 from t_dept")).isSameAs(chain);
            assertThat(chain.notExists(true, "select 1 from t_x")).isSameAs(chain);
            assertThat(chain.addCondition(new SimpleSegment("t.age", 18, SqlKeyword.EQ))).isSameAs(chain);

            assertThat(sql()).contains("EXISTS (select 1 from t_dept)")
                    .contains("(select 1 from t_x)")
                    .contains("t.age=");
        }

        @Test
        @DisplayName("nested / not 生成括号分组，条件落在子 wrapper 而不是父级")
        void nestedGroups() {
            assertThat(chain.nested(true, w -> w.eq(UserEntity::getAge, 1).or().eq(UserEntity::getAge, 2)))
                    .isSameAs(chain);

            assertThat(sql()).contains("(").contains(" OR ").doesNotContain("AND ()");
        }

        @Test
        @DisplayName("or 带条件块时生成 OR (...) 分组")
        void orGroup() {
            chain.eq(UserEntity::getId, 1)
                    .or(true, w -> w.eq(UserEntity::getAge, 1).eq(UserEntity::getUserName, "bob"));

            assertThat(sql()).contains("OR (t.age=#{").contains("t.user_name=#{");
        }

        @Test
        @DisplayName("getSqlSegment / getSqlKeyword 透传到底层 wrapper")
        void passThrough() {
            chain.eq(UserEntity::getAge, 18);

            ParamNameValuePairs pairs = new ParamNameValuePairTranslator(new TableList());
            assertThat(chain.getSqlSegment(pairs)).contains("t.age=#{");
            assertThat(chain.getSqlKeyword()).isEqualTo(chain.getWrapper().getSqlKeyword());
        }

        @Test
        @DisplayName("字符串 join 直拼 SQL")
        void stringJoin() {
            assertThat(chain.leftJoin("t_dept d on d.id = t.id")).isSameAs(chain);
            assertThat(sql()).contains("LEFT JOIN  t_dept d on d.id = t.id");
        }
    }

    @Nested
    @DisplayName("连表条件的落点")
    class Join {

        @Test
        @DisplayName("ON 条件必须落在连表子 wrapper，不能跑到 WHERE")
        void onConditionGoesToJoinSegment() {
            chain.leftJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId));

            String sql = sql();
            assertThat(sql).contains("LEFT JOIN  t_dept d ON (d.id = t.id)");
            // 修复前是 "ON  WHERE (d.id = t.id)"：ON 后为空（语法错误），条件跑到 WHERE 变成内连接
            assertThat(sql).doesNotContain("ON  WHERE").doesNotContain("WHERE (d.id");
        }

        @Test
        @DisplayName("连表回调里的链式调用同样落在连表子 wrapper")
        void chainedCallsInsideJoin() {
            chain.leftJoin(DeptEntity.class, "d", (on, c) -> c.eq(DeptEntity::getId, UserEntity::getId)
                    .or()
                    .eq(DeptEntity::getDeptName, UserEntity::getUserName));

            assertThat(sql()).contains("ON (d.id = t.id OR d.dept_name = t.user_name)")
                    .doesNotContain("ON  WHERE");
        }

        @Test
        @DisplayName("不指定别名时走「默认别名 + 序号」的连表别名")
        void joinWithoutAlias() {
            chain.leftJoin(DeptEntity.class, on -> on.eq(DeptEntity::getId, UserEntity::getId));

            assertThat(sql()).contains("LEFT JOIN  t_dept t1 ON (t1.id = t.id)");
        }

        @Test
        @DisplayName("带 ext 的 join 重载：ON 条件与扩展查询条件都生效")
        void joinWithExt() {
            chain.leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId,
                    w -> w.eq(DeptEntity::getDeptName, "研发"));

            // ext 的条件与 ON 条件同属连表子 wrapper，一起拼在 ON 括号里
            assertThat(sql()).contains("ON (d.id = t.id AND d.dept_name=#{");
        }

        @Test
        @DisplayName("连表后主查询条件仍在 WHERE，互不串味")
        void whereAfterJoin() {
            chain.leftJoin(DeptEntity.class, "d", on -> on.eq(DeptEntity::getId, UserEntity::getId))
                    .eq(UserEntity::getAge, 18);

            String sql = sql();
            assertThat(sql).contains("ON (d.id = t.id)").contains("WHERE (t.age=#{");
        }
    }

    @Nested
    @DisplayName("from / select 一族（SwakQuery 默认实现）")
    class Query {

        @Test
        @DisplayName("from 返回链本身，可继续链式调用")
        void fromReturnsSelf() {
            assertThat(chain.from("t_user_alias", "u")).isSameAs(chain);
            chain.eq(UserEntity::getAge, 18);

            assertThat(sql()).contains("t_user_alias u").contains("u.age=#{")
                    // FROM 换了别名后，条件前缀必须跟着换，不能还是 t.
                    .doesNotContain("t.age");
        }

        @Test
        @DisplayName("from 单参重载等价于不指定别名")
        void fromWithoutAlias() {
            assertThat(chain.from("t_user_alias")).isSameAs(chain);
            assertThat(sql()).contains("FROM t_user_alias t");
        }

        @Test
        @DisplayName("selectAll 先补全字段再从实体类取表名")
        void selectAll() {
            assertThat(chain.selectAll(UserEntity.class)).isSameAs(chain);

            assertThat(sql()).contains("t.id,t.user_name,t.age").doesNotContain("ignore_me");
        }

        @Test
        @DisplayName("select 支持列名、常量、指定别名与过滤谓词")
        void selectVariants() {
            assertThat(chain.select("id", "age")).isSameAs(chain);
            chain.selectConst("1")
                    .selectAs("nick", UserEntity::getUserName)
                    .selectAs("t", UserEntity::getAge, UserEntity::getUserName)
                    .selectAs(UserEntity::getAge, "age_alias")
                    .selectFilter(UserEntity.class, c -> "user_name".equals(c.getColumn()));

            assertThat(sql()).contains("id,age")
                    .contains("nick AS userName")
                    .contains("age AS age_alias")
                    .contains("'1'")
                    // selectFilter 按列名过滤后补进来
                    .contains("t.user_name");
        }
    }

    @Nested
    @DisplayName("非 lambda 链")
    class PlainChain {

        @Test
        @DisplayName("QueryChainWrapper 的 from 同样返回自身")
        void queryChainFrom() {
            QueryChainWrapper<UserEntity> plain = new QueryChainWrapper<>(template, UserEntity.class);
            assertThat(plain.from("t_user_alias", "u")).isSameAs(plain);
            assertThat(plain.from("t_other")).isSameAs(plain);
        }

        @Test
        @DisplayName("Lambda 链的三个构造器与访问器都指向底层 wrapper")
        void lambdaChainAccessors() {
            UserEntity entity = new UserEntity();
            entity.setAge(18);

            LambdaChainWrapper<UserEntity> byEntity = new LambdaChainWrapper<>(template, entity);
            assertThat(byEntity.getWrapper().getEntity()).isSameAs(entity);

            LambdaChainWrapper<UserEntity> plain = new LambdaChainWrapper<>(template);
            assertThat(plain.getBaseMapper()).isSameAs(template);
            assertThat(plain.getChildren()).isSameAs(plain);
            assertThat(plain.getSelectFrom()).isSameAs(plain.getWrapper().getSelectFrom());
            assertThat(plain.getIndex()).isSameAs(plain.getWrapper().getIndex());
            assertThat(plain.getHasAlias()).isSameAs(plain.getWrapper().getHasAlias());
            assertThat(plain.getAlias()).isSameAs(plain.getWrapper().getAlias());

            assertThat(plain.select(UserEntity::getAge)).isSameAs(plain);
            assertThat(plain.getWrapper().getSqlSegment()).contains("age");
        }

        @Test
        @DisplayName("select 列名走 QueryChainWrapper 的委托")
        void queryChainSelect() {
            QueryChainWrapper<UserEntity> plain = new QueryChainWrapper<>(template, UserEntity.class);
            assertThat(plain.select("id", "age")).isSameAs(plain);
            assertThat(plain.getWrapper().getSqlSegment()).contains("id").contains("age");
        }
    }
}
