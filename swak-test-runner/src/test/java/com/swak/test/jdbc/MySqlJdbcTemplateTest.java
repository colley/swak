package com.swak.test.jdbc;

import com.swak.common.dto.SwakPageImpl;
import com.swak.jdbc.conditions.query.QueryWrapper;
import com.swak.jdbc.conditions.update.SaveWrapper;
import com.swak.jdbc.conditions.update.UpdateWrapper;
import com.swak.jdbc.spi.DefaultSwakJdbcTemplate;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DefaultSwakJdbcTemplate} 真库用例。
 * <p>
 * 该模板所有方法都是「把 wrapper 的 BoundSql 直接丢给 JdbcTemplate 执行」，
 * mock 只能验证委派、验证不了 SQL 与参数是否真的对得上（占位符顺序、分页 LIMIT 参数、
 * 空参数时不传数组等分支），所以这里跑真实 MySQL。
 * <p>
 * 连接信息通过系统属性覆盖，默认 127.0.0.1:3306；本地没有库时整类 skip，
 * 不影响其他环境构建。
 */
@DisplayName("SwakJdbcTemplate 真库执行")
class MySqlJdbcTemplateTest {

    private static final String HOST = System.getProperty("swak.test.mysql.host", "127.0.0.1");
    private static final String PORT = System.getProperty("swak.test.mysql.port", "3306");
    private static final String USER = System.getProperty("swak.test.mysql.user", "root");
    private static final String PASSWORD = System.getProperty("swak.test.mysql.password", "123456");
    private static final String URL = "jdbc:mysql://" + HOST + ":" + PORT
            + "/swak_test?useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=Asia/Shanghai&createDatabaseIfNotExist=true";

    private static DriverManagerDataSource dataSource;
    private static DefaultSwakJdbcTemplate template;

    @BeforeAll
    static void setUp() {
        Assumptions.assumeTrue(reachable(), "本地 MySQL 不可用，跳过 DefaultSwakJdbcTemplate 真库用例");
        dataSource = new DriverManagerDataSource(URL, USER, PASSWORD);
        // 走 (DataSource) 构造器，同时覆盖 afterPropertiesSet 的方言探测
        template = new DefaultSwakJdbcTemplate(dataSource);
        template.execute("DROP TABLE IF EXISTS t_user");
        template.execute("CREATE TABLE t_user (id BIGINT PRIMARY KEY, user_name VARCHAR(64), age INT)");
    }

    @AfterAll
    static void tearDown() {
        if (template != null) {
            template.execute("DROP TABLE IF EXISTS t_user");
        }
    }

    @BeforeEach
    void resetData() {
        template.execute("TRUNCATE TABLE t_user");
        template.update("INSERT INTO t_user (id, user_name, age) VALUES (?, ?, ?)", 1L, "alice", 30);
        template.update("INSERT INTO t_user (id, user_name, age) VALUES (?, ?, ?)", 2L, "bob", 25);
        template.update("INSERT INTO t_user (id, user_name, age) VALUES (?, ?, ?)", 3L, "carl", 18);
    }

    @Test
    @DisplayName("带条件的查询会绑定参数并映射成实体")
    void selectListWithParams() {
        List<UserEntity> users = template.selectList(
                new QueryWrapper<>(UserEntity.class).gt("age", 20).orderByAsc("id"));

        assertThat(users).hasSize(2);
        assertThat(users).extracting(UserEntity::getUserName).containsExactly("alice", "bob");
        assertThat(users.get(0).getAge()).isEqualTo(30);
    }

    @Test
    @DisplayName("无参数查询走不带参数数组的分支")
    void selectListWithoutParams() {
        List<UserEntity> users = template.selectList(
                new QueryWrapper<>(UserEntity.class).orderByAsc("id"));

        assertThat(users).hasSize(3);
        assertThat(users).extracting(UserEntity::getId).containsExactly(1L, 2L, 3L);
    }

    @Test
    @DisplayName("selectListMap 两个分支都返回列名到值的映射")
    void selectListMap() {
        List<Map<String, Object>> filtered = template.selectListMap(
                new QueryWrapper<>(UserEntity.class).eq("user_name", "bob"));
        assertThat(filtered).hasSize(1);
        assertThat(filtered.get(0)).containsEntry("user_name", "bob");

        List<Map<String, Object>> all = template.selectListMap(new QueryWrapper<>(UserEntity.class));
        assertThat(all).hasSize(3);
        assertThat(all.get(0)).containsKeys("id", "user_name", "age");
    }

    @Test
    @DisplayName("selectList 指定元素类型，两个分支都可用")
    void selectListWithElementType() {
        List<UserEntity> filtered = template.selectList(
                new QueryWrapper<>(UserEntity.class).le("age", 25), UserEntity.class);
        assertThat(filtered).extracting(UserEntity::getUserName).containsExactlyInAnyOrder("bob", "carl");

        List<UserEntity> all = template.selectList(new QueryWrapper<>(UserEntity.class), UserEntity.class);
        assertThat(all).hasSize(3);
    }

    @Test
    @DisplayName("selectForObject 支持元素类型与自定义 RowMapper")
    void selectForObject() {
        UserEntity single = template.selectForObject(
                new QueryWrapper<>(UserEntity.class).eq("id", 1L), UserEntity.class);
        assertThat(single.getUserName()).isEqualTo("alice");

        // apply 里是字面量 SQL，不产生绑定参数 —— 覆盖空参数数组分支
        UserEntity first = template.selectForObject(
                new QueryWrapper<>(UserEntity.class).apply("id = 1"), UserEntity.class);
        assertThat(first.getId()).isEqualTo(1L);

        String name = template.selectForObject(
                new QueryWrapper<>(UserEntity.class).select("user_name").eq("id", 2L),
                (rs, rowNum) -> rs.getString(1));
        assertThat(name).isEqualTo("bob");

        String anyName = template.selectForObject(
                new QueryWrapper<>(UserEntity.class).select("user_name").apply("id = 3"),
                (rs, rowNum) -> rs.getString(1));
        assertThat(anyName).isEqualTo("carl");
    }

    @Test
    @DisplayName("selectList 支持结果集提取器，两个分支都可用")
    void selectListWithExtractor() {
        List<String> filtered = template.selectList(
                new QueryWrapper<>(UserEntity.class).gt("age", 20).orderByAsc("id"),
                rs -> {
                    List<String> names = new ArrayList<>();
                    while (rs.next()) {
                        names.add(rs.getString("user_name"));
                    }
                    return names;
                });
        assertThat(filtered).containsExactly("alice", "bob");

        List<String> all = template.selectList(new QueryWrapper<>(UserEntity.class).orderByAsc("id"), rs -> {
            List<String> names = new ArrayList<>();
            while (rs.next()) {
                names.add(rs.getString("user_name"));
            }
            return names;
        });
        assertThat(all).containsExactly("alice", "bob", "carl");
    }

    @Test
    @DisplayName("分页查询按 MySQL LIMIT 取数并回填 total")
    void selectPage() {
        SwakPageImpl<UserEntity> page = template.selectPage(
                new SwakPageImpl<>(1, 2),
                new QueryWrapper<>(UserEntity.class).orderByAsc("id"),
                UserEntity.class);

        assertThat(page.getTotal()).isEqualTo(3);
        assertThat(page.getRecords()).extracting(UserEntity::getId).containsExactly(1L, 2L);

        SwakPageImpl<UserEntity> second = template.selectPage(
                new SwakPageImpl<>(2, 2),
                new QueryWrapper<>(UserEntity.class).orderByAsc("id"),
                UserEntity.class);
        assertThat(second.getRecords()).extracting(UserEntity::getId).containsExactly(3L);
    }

    @Test
    @DisplayName("总数为零时分页提前返回，不再查列表")
    void selectPageWithEmptyResult() {
        SwakPageImpl<UserEntity> page = template.selectPage(
                new SwakPageImpl<>(1, 10),
                new QueryWrapper<>(UserEntity.class).gt("age", 1000),
                UserEntity.class);

        assertThat(page.getTotal()).isZero();
        assertThat(page.getRecords()).isEmpty();
    }

    @Test
    @DisplayName("selectMapsPage 返回 Map 记录并支持空结果")
    void selectMapsPage() {
        SwakPageImpl<Map<String, Object>> page = template.selectMapsPage(
                new SwakPageImpl<>(1, 2),
                new QueryWrapper<>(UserEntity.class).orderByAsc("id"));

        assertThat(page.getTotal()).isEqualTo(3);
        assertThat(page.getRecords()).hasSize(2);
        assertThat(page.getRecords().get(0)).containsEntry("user_name", "alice");

        SwakPageImpl<Map<String, Object>> empty = template.selectMapsPage(
                new SwakPageImpl<>(1, 2),
                new QueryWrapper<>(UserEntity.class).eq("user_name", "nobody"));
        assertThat(empty.getTotal()).isZero();
        assertThat(empty.getRecords()).isEmpty();
    }

    @Test
    @DisplayName("update 按条件更新，无参数时也能执行")
    void update() {
        int rows = template.update(new UpdateWrapper<>(UserEntity.class)
                .set(true, "age", 40)
                .eq("id", 1L));
        assertThat(rows).isEqualTo(1);
        assertThat(template.queryForObject("SELECT age FROM t_user WHERE id = 1", Integer.class)).isEqualTo(40);

        // set 里全是字面量 SQL，没有绑定参数 —— 覆盖空参数数组分支
        int all = template.update(new UpdateWrapper<>(UserEntity.class).setSql(true, "age = age + 0"));
        assertThat(all).isEqualTo(3);
    }

    @Test
    @DisplayName("save 拼出 INSERT 并写入数据")
    void save() {
        Map<String, Object> values = new LinkedHashMap<>();
        values.put("id", 9L);
        values.put("user_name", "dave");
        values.put("age", 33);
        int rows = template.save(new SaveWrapper<>(UserEntity.class).addColumn(values));
        assertThat(rows).isEqualTo(1);

        UserEntity saved = template.selectForObject(
                new QueryWrapper<>(UserEntity.class).eq("id", 9L), UserEntity.class);
        assertThat(saved.getUserName()).isEqualTo("dave");
        assertThat(saved.getAge()).isEqualTo(33);
    }

    @Test
    @DisplayName("其它构造器同样能识别 MySQL 方言并执行查询")
    void otherConstructors() {
        DefaultSwakJdbcTemplate fromJdbc = new DefaultSwakJdbcTemplate(new JdbcTemplate(dataSource));
        assertThat(fromJdbc.selectList(new QueryWrapper<>(UserEntity.class), UserEntity.class)).hasSize(3);

        DefaultSwakJdbcTemplate lazy = new DefaultSwakJdbcTemplate(dataSource, true);
        assertThat(lazy.selectList(new QueryWrapper<>(UserEntity.class), UserEntity.class)).hasSize(3);
    }

    private static boolean reachable() {
        try (Connection ignored = DriverManager.getConnection(
                "jdbc:mysql://" + HOST + ":" + PORT + "/?connectTimeout=1500&socketTimeout=1500",
                USER, PASSWORD)) {
            return true;
        } catch (SQLException e) {
            return false;
        }
    }
}
