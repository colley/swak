package com.swak.test.license.spi;

import com.alibaba.fastjson2.JSONObject;
import com.swak.license.spi.config.LicenseCheckExtra;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 授权校验扩展信息的读取语义：每种 getter 都要有类型兜底，不能让空值把调用方打挂。
 */
class LicenseCheckExtraTest {

    @Test
    @DisplayName("三种构造器：空、Map、fastjson JSONObject")
    void constructors() {
        assertThat(new LicenseCheckExtra()).isEmpty();

        Map<String, Object> source = new LinkedHashMap<>();
        source.put("subject", "swak");
        LicenseCheckExtra fromMap = new LicenseCheckExtra(source);
        assertThat(fromMap.getString("subject")).isEqualTo("swak");

        JSONObject json = new JSONObject();
        json.put("eqpAmount", 20);
        LicenseCheckExtra fromJson = new LicenseCheckExtra(json);
        assertThat(fromJson.getInteger("eqpAmount")).isEqualTo(20);
    }

    @Test
    @DisplayName("put 返回自身，支持链式写入并保留插入顺序")
    void fluentPut() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        extra.put("first", 1).put("second", 2);
        assertThat(extra.keySet()).containsExactly("first", "second");
        assertThat(extra.values()).containsExactly(1, 2);
    }

    @Test
    @DisplayName("getString：布尔转大写，缺失时返回空串或指定默认值")
    void getString() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        extra.put("enabled", Boolean.TRUE);
        extra.put("count", 20);

        assertThat(extra.getString("enabled")).isEqualTo("TRUE");
        assertThat(extra.getString("count")).isEqualTo("20");
        assertThat(extra.getString("missing")).isEmpty();
        assertThat(extra.getString("missing", "fallback")).isEqualTo("fallback");
        // 布尔分支同样忽略默认值
        assertThat(extra.getString("enabled", "fallback")).isEqualTo("TRUE");
    }

    @Test
    @DisplayName("getBoolean / getInteger / getLong / getDouble 的默认值分支")
    void numericGetters() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        extra.put("flag", true);
        extra.put("intText", "12");
        extra.put("longText", "34");
        extra.put("doubleText", "1.5");

        assertThat(extra.getBoolean("flag")).isTrue();
        assertThat(extra.getBoolean("missing")).isFalse();
        assertThat(extra.getBoolean("missing", true)).isTrue();

        assertThat(extra.getInteger("intText")).isEqualTo(12);
        assertThat(extra.getInteger("missing")).isZero();
        assertThat(extra.getInteger("missing", 7)).isEqualTo(7);

        assertThat(extra.getLong("longText")).isEqualTo(34L);
        assertThat(extra.getLong("missing")).isZero();
        assertThat(extra.getLong("missing", 9L)).isEqualTo(9L);

        assertThat(extra.getDouble("doubleText")).isEqualTo(1.5d);
        assertThat(extra.getDouble("missing")).isZero();
        assertThat(extra.getDouble("missing", 2.5d)).isEqualTo(2.5d);
    }

    @Test
    @DisplayName("getObject / getMap 原样返回复合类型")
    void objectAndMap() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        Map<String, Object> nested = new LinkedHashMap<>();
        nested.put("a", 1);
        extra.put("nested", nested);
        extra.put("plain", "text");

        assertThat(extra.getObject("nested")).isSameAs(nested);
        assertThat(extra.getObject("missing")).isNull();
        assertThat(extra.getMap("nested")).isNotNull();
        assertThat(extra.getMap("nested").get("a")).isEqualTo(1);
        assertThat(extra.getMap("plain")).isNull();
    }

    @Test
    @DisplayName("getCollection：非集合值返回 null，集合原样返回")
    void getCollection() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        LinkedHashSet<String> set = new LinkedHashSet<>(Arrays.asList("a", "b"));
        extra.put("set", set);
        extra.put("text", "not-a-collection");

        assertThat(extra.getCollection("set")).isSameAs(set);
        assertThat(extra.getCollection("text")).isNull();
        assertThat(extra.getCollection("missing")).isNull();
    }

    @Test
    @DisplayName("getList：List 原样返回，非 List 集合转成 ArrayList，缺失返回 null")
    void getList() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        List<String> list = new ArrayList<>(Arrays.asList("10.0.0.1"));
        LinkedHashSet<String> set = new LinkedHashSet<>(Arrays.asList("00:11:22:33:44:55"));

        extra.put("list", list);
        extra.put("set", set);

        assertThat(extra.getList("list")).isSameAs(list);
        assertThat(extra.getList("set")).isInstanceOf(ArrayList.class).isEqualTo(new ArrayList<>(set));
        assertThat(extra.getList("missing")).isNull();
    }

    @Test
    @DisplayName("getIpAddress / getMacAddress 走 getList 语义")
    void addresses() {
        LicenseCheckExtra extra = new LicenseCheckExtra();
        extra.put("ipAddress", new ArrayList<>(Arrays.asList("10.0.0.1", "10.0.0.2")));
        extra.put("macAddress", new ArrayList<>(Arrays.asList("aa-bb")));

        assertThat(extra.getIpAddress()).containsExactly("10.0.0.1", "10.0.0.2");
        assertThat(extra.getMacAddress()).containsExactly("aa-bb");

        LicenseCheckExtra empty = new LicenseCheckExtra();
        assertThat(empty.getIpAddress()).isNull();
        assertThat(empty.getMacAddress()).isNull();
    }
}
