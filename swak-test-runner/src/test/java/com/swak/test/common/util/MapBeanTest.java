package com.swak.test.common.util;

import com.swak.common.util.MapBean;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link MapBean} 是「查数据库/查配置拿到的裸 Map」到强类型的中间层，
 * 重点是空值回落、布尔大写化、忽略大小写与分隔符差异的键匹配。
 */
@DisplayName("MapBean 取值")
class MapBeanTest {

    @Test
    @DisplayName("构造器复制全部条目，put 返回自身以便链式")
    void constructAndPut() {
        Map<String, Object> source = new LinkedHashMap<>();
        source.put("a", 1);

        MapBean bean = new MapBean(source);
        assertThat(bean).containsEntry("a", 1);

        assertThat(bean.put("b", 2)).isSameAs(bean);
        assertThat(bean).containsEntry("b", 2);
    }

    @Test
    @DisplayName("getString 缺失时返回空串或指定默认值")
    void getStringDefaults() {
        MapBean bean = new MapBean();
        bean.put("name", "swak");
        bean.put("count", 42);

        assertThat(bean.getString("name")).isEqualTo("swak");
        assertThat(bean.getString("count")).isEqualTo("42");
        assertThat(bean.getString("missing")).isEmpty();
        assertThat(bean.getString("missing", "def")).isEqualTo("def");
    }

    @Test
    @DisplayName("布尔值统一转成大写字符串")
    void getStringUpperCasesBoolean() {
        MapBean bean = new MapBean();
        bean.put("on", Boolean.TRUE);
        bean.put("off", Boolean.FALSE);

        assertThat(bean.getString("on")).isEqualTo("TRUE");
        assertThat(bean.getString("off")).isEqualTo("FALSE");
        // 缺失时的默认值不受大写化影响
        assertThat(bean.getString("nope", "true")).isEqualTo("true");
    }

    @Test
    @DisplayName("getStringIgnoreCase 依次尝试原样 / 全小写 / 全大写")
    void getStringIgnoreCase() {
        MapBean bean = new MapBean();
        bean.put("USER_NAME", "swak");

        assertThat(bean.getStringIgnoreCase("user_name")).isEqualTo("swak");
        assertThat(bean.getStringIgnoreCase("USER_NAME")).isEqualTo("swak");
        // 六个候选全部为空时 firstNonBlank 返回 null，而不是空串
        assertThat(bean.getStringIgnoreCase("missing")).isNull();
    }

    @Test
    @DisplayName("getStringIgnoreCase 会把空格与中划线归一成下划线")
    void getStringIgnoreCaseNormalizesSeparators() {
        MapBean bean = new MapBean();
        bean.put("user_name", "swak");

        assertThat(bean.getStringIgnoreCase("user-name")).isEqualTo("swak");
        assertThat(bean.getStringIgnoreCase("user name")).isEqualTo("swak");
    }

    @Test
    @DisplayName("数值取值：缺失回落默认值，字符串可自动转换")
    void numericGetters() {
        MapBean bean = new MapBean();
        bean.put("i", "7");
        bean.put("l", "8");
        bean.put("d", "1.5");
        bean.put("big", 3);

        assertThat(bean.getInteger("i")).isEqualTo(7);
        assertThat(bean.getInteger("missing")).isZero();
        assertThat(bean.getInteger("missing", 9)).isEqualTo(9);
        assertThat(bean.getInteger("big")).isEqualTo(3);

        assertThat(bean.getLong("l")).isEqualTo(8L);
        assertThat(bean.getLong("missing")).isZero();
        assertThat(bean.getLong("missing", 9L)).isEqualTo(9L);

        assertThat(bean.getDouble("d")).isEqualTo(1.5d);
        assertThat(bean.getDouble("missing")).isZero();
        assertThat(bean.getDouble("missing", 9.5d)).isEqualTo(9.5d);
    }

    @Test
    @DisplayName("布尔取值支持字符串与默认值")
    void booleanGetter() {
        MapBean bean = new MapBean();
        bean.put("y", "true");
        bean.put("n", Boolean.FALSE);
        bean.put("junk", "whatever");

        assertThat(bean.getBoolean("y")).isTrue();
        assertThat(bean.getBoolean("n")).isFalse();
        assertThat(bean.getBoolean("missing")).isFalse();
        assertThat(bean.getBoolean("missing", true)).isTrue();
        // 非布尔字面量按 false 处理
        assertThat(bean.getBoolean("junk")).isFalse();
    }

    @Test
    @DisplayName("getMap 只在值为 Map 时返回，否则 null")
    @SuppressWarnings("unchecked")
    void getMap() {
        Map<String, Object> nested = Map.of("k", "v");
        MapBean bean = new MapBean();
        bean.put("nested", nested);
        bean.put("scalar", "x");

        assertThat((Map<String, Object>) bean.getMap("nested")).containsEntry("k", "v");
        assertThat(bean.getMap("scalar")).isNull();
        assertThat(bean.getMap("missing")).isNull();
    }

    @Test
    @DisplayName("getCollection 只认 Collection，getList 额外把非 List 集合转成 ArrayList")
    @SuppressWarnings("unchecked")
    void collectionAndList() {
        MapBean bean = new MapBean();
        bean.put("list", List.of(1, 2));
        bean.put("set", new LinkedHashSet<>(List.of(3, 4)));
        bean.put("scalar", "x");

        assertThat((Collection<Object>) bean.getCollection("list")).containsExactly(1, 2);
        assertThat(bean.getCollection("scalar")).isNull();
        assertThat(bean.getCollection("missing")).isNull();

        assertThat(bean.getList("list")).isEqualTo(List.of(1, 2));
        assertThat(bean.getList("set")).isInstanceOf(java.util.ArrayList.class).hasSize(2);
        assertThat(bean.getList("scalar")).isNull();
        assertThat(bean.getList("missing")).isNull();
    }

    @Test
    @DisplayName("getObject 原样返回，不做过期转换")
    void getObject() {
        Object raw = new Object();
        MapBean bean = new MapBean();
        bean.put("raw", raw);

        assertThat(bean.getObject("raw")).isSameAs(raw);
        assertThat(bean.getObject("missing")).isNull();
    }
}
