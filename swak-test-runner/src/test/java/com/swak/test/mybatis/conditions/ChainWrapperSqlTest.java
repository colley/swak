package com.swak.test.mybatis.conditions;

import com.swak.common.dto.SwakPage;
import com.swak.jdbc.conditions.SwakWrapper;
import com.swak.jdbc.conditions.chain.LambdaChainWrapper;
import com.swak.jdbc.conditions.chain.LambdaSaveChainWrapper;
import com.swak.jdbc.conditions.chain.LambdaUpdateChainWrapper;
import com.swak.jdbc.conditions.chain.QueryChainWrapper;
import com.swak.jdbc.conditions.chain.SaveChainWrapper;
import com.swak.jdbc.conditions.chain.UpdateChainWrapper;
import com.swak.jdbc.segments.SimpleSegment;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.spi.SwakJdbcTemplate;
import com.swak.test.mybatis.fixture.DeptEntity;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 链式 wrapper（{@code QueryChainWrapper} 等）对底层 wrapper 的委托，以及终结操作的委派。
 */
@DisplayName("链式 wrapper")
class ChainWrapperSqlTest {

    private SwakJdbcTemplate template;

    @BeforeEach
    void setUp() {
        template = mock(SwakJdbcTemplate.class);
    }

    @Test
    @DisplayName("条件委托给底层 QueryWrapper 并生成 SQL")
    void queryDelegatesConditions() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.eq(UserEntity::getUserName, "bob")
                .ne(UserEntity::getAge, 1)
                .gt(UserEntity::getAge, 10)
                .ge(UserEntity::getAge, 11)
                .lt(UserEntity::getAge, 60)
                .le(UserEntity::getAge, 59)
                .like(UserEntity::getUserName, "bo")
                .notLike(UserEntity::getUserName, "xy")
                .likeLeft(UserEntity::getUserName, "bo")
                .likeRight(UserEntity::getUserName, "bo")
                .between(UserEntity::getAge, 1, 9)
                .notBetween(UserEntity::getAge, 1, 9)
                .isNotNull(UserEntity::getAge)
                .in(UserEntity::getAge, List.of(1, 2))
                .notIn(UserEntity::getAge, List.of(3))
                .inSql(UserEntity::getId, "select id from t_dept")
                .notInSql(UserEntity::getId, "select id from t_dept");

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("t.user_name=#{").contains("t.age<>#{");
        assertThat(sql).contains("BETWEEN").contains("NOT BETWEEN").contains("IS NOT NULL")
                .contains("IN(select id from t_dept)").contains("NOT IN(select id from t_dept)");
    }

    @Test
    @DisplayName("字符串列名的条件同样委托")
    void queryDelegatesStringColumns() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.eq("user_name", "bob")
                .ne("age", 1)
                .between("age", 1, 9)
                .notBetween("age", 1, 9)
                .like("user_name", "bo")
                .isNull("nick")
                .in("age", List.of(1))
                .notIn("age", List.of(2))
                .inSql("id", "select 1")
                .notInSql("id", "select 2");

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("user_name=#{").contains("BETWEEN")
                .contains("IS NULL").contains("IN(select 1)");
    }

    @Test
    @DisplayName("allEqStr 按字符串列名批量拼条件")
    void allEqStr() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.allEqStr(Map.of("user_name", "bob"), true);

        assertThat(chain.getWrapper().getSqlSegment()).contains("user_name=#{");
    }

    @Test
    @DisplayName("分组、排序与尾缀片段")
    void groupOrderAndTail() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.groupBy(UserEntity::getAge)
                .orderBy(true, false, UserEntity::getAge)
                .last(true, "limit 10");

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("GROUP BY t.age").contains("ORDER BY t.age").contains("DESC")
                .contains("limit 10");
    }

    @Test
    @DisplayName("and / or / nested / not 生成括号分组")
    void nestedConditions() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.eq(UserEntity::getId, 1)
                .and(w -> w.eq(UserEntity::getAge, 1).or().eq(UserEntity::getAge, 2))
                .not(w -> w.eq(UserEntity::getUserName, "x"));

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("AND (t.age=").contains(" OR ").contains("NOT");
    }

    @Test
    @DisplayName("apply / exists / having 直接落 SQL 片段")
    void rawFragments() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.apply("age > {0}", 18)
                .exists("select 1 from t_dept")
                .notExists("select 1 from t_other")
                .groupBy("age")
                .having("count(1) > {0}", 1);

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("age > ").contains("EXISTS").contains("NOT").contains("HAVING");
    }

    @Test
    @DisplayName("连表经链式入口透传")
    void joinDelegates() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.leftJoin(DeptEntity.class, "d", DeptEntity::getId, UserEntity::getId);

        assertThat(chain.getWrapper().getSqlSegment()).contains("LEFT JOIN  t_dept d");
    }

    @Test
    @DisplayName("终结操作委派给模板")
    void terminalsDelegate() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.selectList(any())).thenReturn(List.of(new UserEntity()));
        when(mock.selectList(any(SwakWrapper.class), any(Class.class))).thenReturn(List.of(new UserEntity()));
        when(mock.selectOne(any())).thenReturn(new UserEntity());
        when(mock.selectListMap(any())).thenReturn(List.of(Map.of("id", 1)));

        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(mock, UserEntity.class);

        assertThat(chain.list()).hasSize(1);
        assertThat(chain.list(UserEntity.class)).hasSize(1);
        assertThat(chain.listMap()).hasSize(1);
        assertThat(chain.one()).isNotNull();
        assertThat(chain.oneOpt()).isPresent();

        verify(mock).selectList(any());
        verify(mock).selectListMap(any());
        // one() 与 oneOpt() 都会触达 selectOne。
        verify(mock, org.mockito.Mockito.atLeastOnce()).selectOne(any());
    }

    @Test
    @DisplayName("oneOpt 在无结果时返回空 Optional")
    void oneOptEmpty() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.selectOne(any())).thenReturn(null);

        assertThat(new QueryChainWrapper<UserEntity>(mock, UserEntity.class).oneOpt()).isEmpty();
    }

    @Test
    @DisplayName("分页查询委派给 selectPage")
    void pageDelegates() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        SwakPage<UserEntity> page = SwakPage.of(1, 10);
        when(mock.selectPage(any(SwakPage.class), any(SwakWrapper.class))).thenReturn(page);

        SwakPage<UserEntity> result = new QueryChainWrapper<UserEntity>(mock, UserEntity.class).page(page);

        assertThat(result).isSameAs(page);
        verify(mock).selectPage(any(SwakPage.class), any(SwakWrapper.class));
    }

    @Test
    @DisplayName("更新链：set 渲染后按影响行数返回布尔")
    void updateChain() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.update(any(SwakWrapper.class))).thenReturn(1);

        UpdateChainWrapper<UserEntity> chain = new UpdateChainWrapper<>(mock, UserEntity.class);
        chain.set("user_name", "bob").setSql("age = 20").eq(UserEntity::getId, 1);

        assertThat(chain.update()).isTrue();
        assertThat(chain.getSqlSet()).contains("user_name=").contains("age = 20");
    }

    @Test
    @DisplayName("更新链影响 0 行时返回 false")
    void updateChainNoRow() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.update(any(SwakWrapper.class))).thenReturn(0);

        UpdateChainWrapper<UserEntity> chain = new UpdateChainWrapper<>(mock, UserEntity.class);
        chain.set("user_name", "bob").eq(UserEntity::getId, 1);

        assertThat(chain.update()).isFalse();
    }

    @Test
    @DisplayName("remove 把关键字切成 DELETE 并委派 update")
    void removeChain() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.update(any(SwakWrapper.class))).thenReturn(1);

        UpdateChainWrapper<UserEntity> chain = new UpdateChainWrapper<>(mock, UserEntity.class);
        chain.eq(UserEntity::getId, 1);

        assertThat(chain.remove()).isTrue();
        assertThat(chain.getWrapper().getSqlSegment()).contains("DELETE").doesNotContain("SET");
    }

    @Test
    @DisplayName("保存链：addColumn/addValue 后委派 save")
    void saveChain() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.save(any())).thenReturn(1);

        SaveChainWrapper<UserEntity> chain = new SaveChainWrapper<>(mock, UserEntity.class);
        chain.addColumn("user_name").addValue("user_name", "bob");
        chain.addColumn(Map.of("age", 20));

        assertThat(chain.save()).isTrue();
        assertThat(chain.getSqlSet()).contains("user_name").contains("age");
    }

    @Test
    @DisplayName("Lambda 链式入口按字段映射列名")
    void lambdaChain() {
        LambdaChainWrapper<UserEntity> chain = new LambdaChainWrapper<>(template, UserEntity.class);
        chain.eq(UserEntity::getAge, 1).orderBy(true, true, UserEntity::getAge);

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("t.age=#{").contains("ORDER BY t.age").contains("ASC");
    }

    @Test
    @DisplayName("Lambda 更新链与保存链的 set/addColumn")
    void lambdaUpdateAndSaveChain() {
        SwakJdbcTemplate mock = mock(SwakJdbcTemplate.class);
        when(mock.update(any(SwakWrapper.class))).thenReturn(1);
        when(mock.save(any())).thenReturn(1);

        LambdaUpdateChainWrapper<UserEntity> update = new LambdaUpdateChainWrapper<>(mock, UserEntity.class);
        update.set(UserEntity::getAge, 20).eq(UserEntity::getId, 1);
        assertThat(update.update()).isTrue();
        assertThat(update.getSqlSet()).contains("age=");

        LambdaSaveChainWrapper<UserEntity> save = new LambdaSaveChainWrapper<>(mock, UserEntity.class);
        save.addColumn(UserEntity::getUserName, "bob");
        assertThat(save.save()).isTrue();
        assertThat(save.getSqlSet()).contains("user_name");
    }

    @Test
    @DisplayName("setEntity / setEntityClass 透传到底层 wrapper")
    void entitySetter() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template);
        UserEntity entity = new UserEntity();
        entity.setAge(18);

        chain.setEntity(entity);
        chain.setEntityClass(UserEntity.class);

        assertThat(chain.getWrapper().getEntity()).isSameAs(entity);
        assertThat(chain.getWrapper().getEntityClass()).isEqualTo(UserEntity.class);
    }

    @Test
    @DisplayName("addCondition 与自定义连表关键字直接落片段")
    void rawConditionAndJoin() {
        QueryChainWrapper<UserEntity> chain = new QueryChainWrapper<>(template, UserEntity.class);

        chain.addCondition(new SimpleSegment("t.age", 18, SqlKeyword.EQ))
                .join(SqlKeyword.LEFT_JOIN, true, "t_dept d on d.id = t.id");

        String sql = chain.getWrapper().getSqlSegment();
        assertThat(sql).contains("t.age").contains("JOIN");
    }
}
