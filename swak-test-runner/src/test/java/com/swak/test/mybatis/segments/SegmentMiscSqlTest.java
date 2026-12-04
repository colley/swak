package com.swak.test.mybatis.segments;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.jdbc.enums.SqlKeyword;
import com.swak.jdbc.enums.SqlLikeMode;
import com.swak.jdbc.segments.AliasColumnSegment;
import com.swak.jdbc.segments.ApplySqlSegment;
import com.swak.jdbc.segments.ColumnSegment;
import com.swak.jdbc.segments.ConstColumnSegment;
import com.swak.jdbc.segments.LikeSegment;
import com.swak.jdbc.segments.StringSqlSegment;
import com.swak.jdbc.toolkit.JdbcRestrictions;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 剩余零散片段：HAVING、LIKE 的四种模式与忽略大小写、原始 SQL 片段。
 */
@DisplayName("零散片段")
class SegmentMiscSqlTest {

    private static ParamNameValuePairs pairs() {
        return new ParamNameValuePairTranslator();
    }

    @Test
    @DisplayName("having 按条件渲染，空白与 condition=false 都不产出")
    void having() {
        String sql = new QueryWrapper<>(UserEntity.class).groupBy("age").having(true, "count(*) > 1").getSqlSegment();
        assertThat(sql).contains("GROUP BY t.age").contains("HAVING").contains("count(*) > 1");

        // 带参数走 StringSqlSegment 的 {0} 占位
        assertThat(new QueryWrapper<>(UserEntity.class).groupBy("age").having(true, "count(*) > {0}", 5).getSqlSegment())
                .contains("HAVING").contains("#{");

        assertThat(new QueryWrapper<>(UserEntity.class).groupBy("age").having(false, "count(*) > 1").getSqlSegment())
                .doesNotContain("HAVING");
        assertThat(new QueryWrapper<>(UserEntity.class).groupBy("age").having(true, "  ").getSqlSegment())
                .doesNotContain("HAVING");
        // 没有 group by 时 HAVING 仍然要输出（整表聚合）
        assertThat(new QueryWrapper<>(UserEntity.class).having(true, "count(*) > 1").getSqlSegment())
                .contains("HAVING").doesNotContain("GROUP BY");
    }

    @Test
    @DisplayName("LIKE 四种模式与忽略大小写")
    void likeModes() {
        assertThat(new LikeSegment("name", "bob").getSqlSegment(pairs())).isEqualTo("name LIKE #{name}");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.LEFT).getSqlSegment(pairs()))
                .isEqualTo("name LIKE CONCAT('%',#{name})");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.RIGHT).getSqlSegment(pairs()))
                .isEqualTo("name LIKE CONCAT(#{name},'%')");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.ANYWHERE).getSqlSegment(pairs()))
                .isEqualTo("name LIKE CONCAT('%',#{name},'%')");

        assertThat(JdbcRestrictions.likeIgnoreCase("name", "bob").getSqlSegment(pairs()))
                .isEqualTo("lower(name) LIKE #{name}");
        assertThat(JdbcRestrictions.likeIgnoreCase("name", "bob", SqlLikeMode.RIGHT).getSqlSegment(pairs()))
                .startsWith("lower(name) LIKE CONCAT(#{name}");
        assertThat(JdbcRestrictions.notLike("name", "bob", SqlLikeMode.ANYWHERE).getSqlSegment(pairs()))
                .startsWith("name NOT LIKE CONCAT('%'");
        assertThat(JdbcRestrictions.like("name", "bob", SqlLikeMode.LEFT).getSqlSegment(pairs()))
                .startsWith("name LIKE CONCAT('%'");

        assertThat(new LikeSegment("name", "bob").toString()).isEqualTo("name LIKE bob");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.LEFT).toString()).isEqualTo("name LIKE CONCAT('%',bob)");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.RIGHT).toString()).isEqualTo("name LIKE CONCAT(bob,'%')");
        assertThat(new LikeSegment("name", "bob", SqlLikeMode.ANYWHERE).toString())
                .isEqualTo("name LIKE CONCAT('%',bob,'%')");
    }

    @Test
    @DisplayName("接口默认实现与参数容器去重")
    void interfaceDefaults() {
        // AliasColumnSegment 用 Lombok getter 遮住了接口默认方法，取常量列片段的默认值
        ColumnSegment column = ConstColumnSegment.constant("x");
        assertThat(column.getTableAlias()).isEmpty();

        // WhereStrWrapper 的 @Getter 字段/translator 的 clear 实现会遮住接口默认方法，这里只验默认别名
        ParamNameValuePairs pairs = pairs();
        assertThat(pairs.addParameter("a", 1)).isEqualTo("a");
        assertThat(pairs.containParameter("a")).isTrue();
        assertThat(pairs.addParameter("a", 2)).isNotEqualTo("a");
    }

    @Test
    @DisplayName("原始 SQL 片段替换 {n} 占位并支持 toString")
    void stringSqlSegment() {
        StringSqlSegment seg = new StringSqlSegment("{0}={1}", new Object[]{"name", "bob"});
        assertThat(seg.getSqlSegment(pairs())).contains("=#{").doesNotContain("{0}");
        // 渲染不能就地改写片段，否则分页 count 二次渲染会引用上一轮的参数名
        assertThat(seg.toString()).isEqualTo("{0}={1}");
        assertThat(seg.getSqlSegment(pairs())).contains("=#{").doesNotContain("{0}");
        assertThat(StringSqlSegment.apply("1=1").getSqlSegment(pairs())).isEqualTo("1=1");
        assertThat(StringSqlSegment.apply("a={0}", new Object[]{1}).getSqlSegment(pairs())).startsWith("a=#{");

        ApplySqlSegment apply = new ApplySqlSegment();
        apply.apply("a=1", "b=2");
        assertThat(apply.getSqlSegment(pairs())).isEqualTo("a=1b=2");
        assertThat(ApplySqlSegment.apply("c={0}", 3).getSqlSegment(pairs())).startsWith("c=#{");
        apply.apply(JdbcRestrictions.eq("d", 4));
        assertThat(apply.getSqlSegment(pairs())).contains("d=#{d}");
        assertThat(apply.getSqlKeyword()).isEqualTo(SqlKeyword.APPLY);
    }
}
