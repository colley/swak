package com.swak.test.common.util;

import com.swak.common.util.OrderedProperties;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.StringReader;
import java.io.StringWriter;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link OrderedProperties} 覆盖：有序写入、{@code getProperty} 读得到、{@code load}/{@code store}
 * 往返保持插入顺序、非字符串键值被 stringPropertyNames 过滤。
 */
@DisplayName("OrderedProperties 有序配置")
class OrderedPropertiesTest {

    @Test
    @DisplayName("put 保持插入顺序，size/isEmpty/containsKey 走有序 Map")
    void insertionOrder() {
        OrderedProperties props = new OrderedProperties();
        assertThat(props.isEmpty()).isTrue();

        props.put("b", "2");
        props.put("a", "1");
        props.put("c", "3");

        assertThat(props.size()).isEqualTo(3);
        assertThat(props.isEmpty()).isFalse();
        assertThat(props.get("a")).isEqualTo("1");
        assertThat(props.containsKey("c")).isTrue();
        assertThat(props.containsKey("nope")).isFalse();
        assertThat(Collections.list(props.keys())).containsExactly("b", "a", "c");
        assertThat(Collections.list(props.elements())).containsExactly("2", "1", "3");
    }

    @Test
    @DisplayName("getProperty 能读到 put 进来的值，缺省时返回默认值")
    void getProperty() {
        OrderedProperties props = new OrderedProperties();
        props.put("k", "v");

        assertThat(props.getProperty("k")).isEqualTo("v");
        assertThat(props.getProperty("missing")).isNull();
        assertThat(props.getProperty("missing", "def")).isEqualTo("def");
        assertThat(props.getProperty("k", "def")).isEqualTo("v");
    }

    @Test
    @DisplayName("load 之后 getProperty 也能读到（不再恒为 null）")
    void loadThenGetProperty() throws Exception {
        OrderedProperties props = new OrderedProperties();
        props.load(new StringReader("x=9\ny=8\n"));

        assertThat(props.getProperty("x")).isEqualTo("9");
        assertThat(props.getProperty("y")).isEqualTo("8");
        assertThat(props.stringPropertyNames()).containsExactly("x", "y");
    }

    @Test
    @DisplayName("store 按插入顺序写出，不含 Hashtable 的随机顺序")
    void storeKeepsOrder() throws Exception {
        OrderedProperties props = new OrderedProperties();
        props.put("b", "2");
        props.put("a", "1");
        props.put("c", "3");

        StringWriter writer = new StringWriter();
        props.store(writer, null);

        List<String> lines = writer.toString().lines()
                .filter(line -> !line.startsWith("#"))
                .filter(line -> !line.isBlank())
                .toList();
        assertThat(lines).containsExactly("b=2", "a=1", "c=3");
    }

    @Test
    @DisplayName("stringPropertyNames 只收集键值都是 String 的项")
    void stringPropertyNames() {
        OrderedProperties props = new OrderedProperties();
        props.put("s", "v");
        props.put("int-key-value", 1);
        props.put(2, "int-key");

        assertThat(props.stringPropertyNames()).containsExactly("s");
    }

    @Test
    @DisplayName("remove 后顺序与内容同步更新")
    void remove() {
        OrderedProperties props = new OrderedProperties();
        props.put("a", "1");
        props.put("b", "2");

        assertThat(props.remove("a")).isEqualTo("1");
        assertThat(props.size()).isEqualTo(1);
        assertThat(props.getProperty("a")).isNull();
        assertThat(Collections.list(props.keys())).containsExactly("b");
    }

    @Test
    @DisplayName("entrySet 直接暴露有序 Map 的视图")
    void entrySet() {
        OrderedProperties props = new OrderedProperties();
        props.put("a", "1");

        assertThat(props.entrySet()).hasSize(1);
        assertThat(props.entrySet().iterator().next().getKey()).isEqualTo("a");
    }
}
