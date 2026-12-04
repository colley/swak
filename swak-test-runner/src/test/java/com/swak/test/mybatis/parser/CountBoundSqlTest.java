package com.swak.test.mybatis.parser;

import com.swak.common.dto.SwakPage;
import com.swak.common.dto.SwakPageImpl;
import com.swak.jdbc.parser.CountBoundSql;
import com.swak.jdbc.parser.ParameterMapping;
import com.swak.jdbc.parser.StaticBoundSql;
import com.swak.jdbc.parser.SwakBoundSql;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 分页 count SQL 的优化包装。
 * <p>
 * `CountBoundSql` 之前没有任何用例：它决定 count 语句长什么样，
 * 一旦 SQL 改写错了，分页总数会静默错掉（而不是报错）。
 */
@DisplayName("CountBoundSql")
class CountBoundSqlTest {

    private static SwakBoundSql bound(String sql) {
        List<ParameterMapping> mappings = new ArrayList<>();
        Map<String, Object> params = new HashMap<>();
        return new StaticBoundSql(sql, mappings, params);
    }

    @Test
    @DisplayName("简单查询改写为 COUNT(1)")
    void optimizeSimpleQuery() {
        CountBoundSql count = new CountBoundSql(new SwakPageImpl<>(), bound("select id, name from t_user where age > 1"));

        assertThat(count.getSql()).containsIgnoringCase("COUNT(1)");
        assertThat(count.getSql()).containsIgnoringCase("t_user");
        assertThat(count.getSql()).doesNotContainIgnoringCase("order by");
        assertThat(count.getParamObjectValues()).isEmpty();
        assertThat(count.getAdditionalParameters()).isEmpty();
        assertThat(count.getParameterMapping()).isEmpty();
    }

    @Test
    @DisplayName("带 order by 的查询会去掉排序，避免 count 无谓排序")
    void optimizeOrderBy() {
        CountBoundSql count = new CountBoundSql(new SwakPageImpl<>(),
                bound("select id from t_user order by id desc"));

        assertThat(count.getSql()).containsIgnoringCase("COUNT(1)");
        assertThat(count.getSql().toLowerCase()).doesNotContain("order by");
    }
}
