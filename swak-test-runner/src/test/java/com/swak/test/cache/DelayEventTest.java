package com.swak.test.cache;

import com.swak.cache.queue.DelayEvent;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 延迟队列事件载体：{@link DelayEvent}。
 * <p>
 * 这个类被 Redisson 序列化后跨进程传输，同时又被放进有序集合做比较，
 * 所以 {@code equals/hashCode/compareTo} 三者必须自洽；任一写错都会造成
 * 「事件入队后再也取不出来」或「重复事件被合并」。
 */
@DisplayName("延迟队列事件")
class DelayEventTest {

    @Test
    @DisplayName("构造时拒绝空数据，但保留无参构造给反序列化用")
    void construction() {
        assertThatThrownBy(() -> new DelayEvent<>(null))
                .isInstanceOf(NullPointerException.class)
                .hasMessageContaining("data must be not null");

        DelayEvent<String> event = new DelayEvent<>("payload");
        assertThat(event.getData()).isEqualTo("payload");

        // 无参构造出的对象 data 为 null，序列化框架随后回填
        DelayEvent<String> empty = new DelayEvent<>();
        assertThat(empty.getData()).isNull();
        empty.setData("later");
        assertThat(empty.getData()).isEqualTo("later");
    }

    @Test
    @DisplayName("equals 按数据判等，数组类型走深度比较")
    void equalsByData() {
        DelayEvent<String> event = new DelayEvent<>("a");

        assertThat(event).isEqualTo(event);
        assertThat(event).isEqualTo(new DelayEvent<>("a"));
        assertThat(event).isNotEqualTo(new DelayEvent<>("b"));
        assertThat(event).isNotEqualTo(null);
        assertThat(event).isNotEqualTo("a");

        // 数组不深度比较就会因为引用不同而判不等，事件会被重复投递
        assertThat(new DelayEvent<>(new int[]{1, 2})).isEqualTo(new DelayEvent<>(new int[]{1, 2}));
        assertThat(new DelayEvent<>(new int[]{1, 2})).isNotEqualTo(new DelayEvent<>(new int[]{1, 3}));

        // 两个未填数据的事件也算相等
        assertThat(new DelayEvent<>()).isEqualTo(new DelayEvent<>());
    }

    @Test
    @DisplayName("hashCode 与 data 一致，空数据固定为 0")
    void hashCodeFollowsData() {
        assertThat(new DelayEvent<>("a").hashCode())
                .isEqualTo(new DelayEvent<>("a").hashCode())
                .isNotEqualTo(new DelayEvent<>("b").hashCode());

        assertThat(new DelayEvent<>().hashCode()).isZero();
    }

    @Test
    @DisplayName("toString 直接透出数据本身，便于日志排查")
    void toStringDelegatesToData() {
        assertThat(new DelayEvent<>(123)).hasToString("123");
        assertThatThrownBy(() -> new DelayEvent<>().toString()).isInstanceOf(NullPointerException.class);
    }

    @Test
    @DisplayName("compareTo 按数据的字符串形式排序，保证入队顺序稳定")
    void compareToUsesStringForm() {
        assertThat(new DelayEvent<>("a").compareTo(new DelayEvent<>("b"))).isNegative();
        assertThat(new DelayEvent<>("b").compareTo(new DelayEvent<>("a"))).isPositive();
        assertThat(new DelayEvent<>("a").compareTo(new DelayEvent<>("a"))).isZero();

        // 数字按字符串比较，与 toString 的口径保持一致
        assertThat(new DelayEvent<>(2).compareTo(new DelayEvent<>(10))).isPositive();
    }
}
