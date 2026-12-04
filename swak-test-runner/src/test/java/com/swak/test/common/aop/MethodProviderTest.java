package com.swak.test.common.aop;

import com.swak.common.aop.MethodProvider;
import io.gitee.swak.fixture.aop.MethodFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link MethodProvider} 覆盖：桥接方法还原成真实方法（单参/双参）、非桥方法原样返回、结果缓存。
 */
@DisplayName("MethodProvider 桥方法还原")
class MethodProviderTest {

    private final MethodProvider provider = MethodProvider.getInstance();

    private static Method bridgeOf(Class<?> type) {
        return Arrays.stream(type.getDeclaredMethods())
                .filter(Method::isBridge)
                .findFirst()
                .orElseThrow(() -> new AssertionError("没有桥方法: " + type));
    }

    @Test
    @DisplayName("getInstance 返回单例")
    void singleton() {
        assertThat(MethodProvider.getInstance()).isSameAs(provider);
    }

    @Test
    @DisplayName("单参数桥方法还原成 compareTo(Person)")
    void unbridgeSingleParam() throws Exception {
        Method bridge = bridgeOf(MethodFixtures.Person.class);
        assertThat(bridge.isBridge()).isTrue();

        Method real = provider.unbride(bridge, MethodFixtures.Person.class);

        assertThat(real.isBridge()).isFalse();
        assertThat(real.getName()).isEqualTo("compareTo");
        assertThat(real.getParameterTypes()).containsExactly(MethodFixtures.Person.class);
        assertThat(real.getReturnType()).isEqualTo(int.class);
    }

    @Test
    @DisplayName("双参数桥方法还原成 compare(Person,Person)")
    void unbridgeTwoParams() throws Exception {
        Method bridge = bridgeOf(MethodFixtures.PersonComparator.class);

        Method real = provider.unbride(bridge, MethodFixtures.PersonComparator.class);

        assertThat(real.isBridge()).isFalse();
        assertThat(real.getName()).isEqualTo("compare");
        assertThat(real.getParameterTypes())
                .containsExactly(MethodFixtures.Person.class, MethodFixtures.Person.class);
    }

    @Test
    @DisplayName("同一桥方法第二次取走缓存，返回同一 Method 实例")
    void cached() throws Exception {
        Method bridge = bridgeOf(MethodFixtures.Person.class);

        Method first = provider.unbride(bridge, MethodFixtures.Person.class);
        Method second = provider.unbride(bridge, MethodFixtures.Person.class);

        assertThat(second).isSameAs(first);
    }

    @Test
    @DisplayName("非桥方法原样返回，不做解析")
    void nonBridgeUntouched() throws Exception {
        Method declared = MethodFixtures.Person.class.getDeclaredMethod("compareTo", MethodFixtures.Person.class);

        assertThat(provider.unbride(declared, MethodFixtures.Person.class)).isSameAs(declared);
    }
}
