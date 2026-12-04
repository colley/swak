package com.swak.test.mybatis.segments;

import com.swak.jdbc.common.SwakColumnRowMapper;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link SwakColumnRowMapper} 在「基本类型 / 实体」两种目标类型下的映射。
 * <p>
 * `DefaultSwakJdbcTemplate` 的 query / queryForObject 全都走它，之前完全没覆盖；
 * 这里用 H2 内存库跑真实 ResultSet，避免用手写 stub 掩盖列名与类型转换。
 */
@DisplayName("SwakColumnRowMapper")
class SwakColumnRowMapperTest {

    private static Connection h2() throws Exception {
        Connection connection = DriverManager.getConnection("jdbc:h2:mem:rowmapper_" + System.nanoTime());
        try (Statement statement = connection.createStatement()) {
            statement.execute("create table t_user(id bigint, user_name varchar(32), age int)");
            statement.execute("insert into t_user values(1, 'bob', 18)");
        }
        return connection;
    }

    @Test
    @DisplayName("实体类型按列名映射到 Bean 属性")
    void mapsBean() throws Exception {
        try (Connection connection = h2();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("select id, user_name, age from t_user")) {

            assertThat(rs.next()).isTrue();
            UserEntity user = new SwakColumnRowMapper<>(UserEntity.class).mapRow(rs, 0);

            assertThat(user.getId()).isEqualTo(1L);
            assertThat(user.getUserName()).isEqualTo("bob");
            assertThat(user.getAge()).isEqualTo(18);
        }
    }

    @Test
    @DisplayName("基本类型走单列映射")
    void mapsPrimitive() throws Exception {
        try (Connection connection = h2();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("select age from t_user")) {

            assertThat(rs.next()).isTrue();
            SwakColumnRowMapper<Integer> mapper = new SwakColumnRowMapper<>(Integer.class);
            assertThat(mapper.mapRow(rs, 0)).isEqualTo(18);
        }
    }

    @Test
    @DisplayName("setRequiredType 可以重置目标类型")
    void resetsRequiredType() throws Exception {
        @SuppressWarnings({"rawtypes", "unchecked"})
        SwakColumnRowMapper mapper = new SwakColumnRowMapper(UserEntity.class);
        mapper.setRequiredType(Integer.class);

        try (Connection connection = h2();
             Statement statement = connection.createStatement();
             ResultSet rs = statement.executeQuery("select age from t_user")) {
            assertThat(rs.next()).isTrue();
            assertThat(mapper.mapRow(rs, 0)).isEqualTo(18);
        }
    }
}
