package com.swak.test.autoconfigure;

import com.swak.autoconfigure.condition.ClassBeanFiltering;
import com.swak.autoconfigure.condition.ConditionalSymbol;
import io.gitee.swak.fixture.condition.ConditionFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

import java.util.Arrays;
import java.util.Collections;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * swak 自带的四个装配条件：
 * {@code @EnvironmentConditional}（按 profile 判环境）、{@code @ConditionalExtOnProperty}
 * （带比较符号的属性条件）、{@link ConditionalSymbol} 的符号解析，以及类存在性过滤。
 */
class ConditionalAnnotationsTest {

    // ---------------------------------------------------------------- 符号

    @Test
    @DisplayName("符号解析：四个已知符号与未知符号")
    void symbolLookup() {
        assertThat(ConditionalSymbol.of("=")).isEqualTo(ConditionalSymbol.EQ);
        assertThat(ConditionalSymbol.of("≠")).isEqualTo(ConditionalSymbol.NE);
        assertThat(ConditionalSymbol.of("IS_EMPTY")).isEqualTo(ConditionalSymbol.IS_EMPTY);
        assertThat(ConditionalSymbol.of("NOT_EMPTY")).isEqualTo(ConditionalSymbol.IS_NOT_EMPTY);
        assertThat(ConditionalSymbol.of(">=")).isNull();
        assertThat(ConditionalSymbol.map("=")).isEqualTo(ConditionalSymbol.EQ);
        assertThat(ConditionalSymbol.map("??")).isNull();
        assertThat(ConditionalSymbol.EQ.getValue()).isEqualTo("=");
    }

    @Test
    @DisplayName("只有 IS_EMPTY 被当作「空符号」")
    void isEmptySymbol() {
        assertThat(ConditionalSymbol.isEmpty(ConditionalSymbol.IS_EMPTY)).isTrue();
        assertThat(ConditionalSymbol.isEmpty(ConditionalSymbol.EQ)).isFalse();
        assertThat(ConditionalSymbol.isEmpty(null)).isFalse();
    }

    // ---------------------------------------------------------------- 环境条件

    private final ApplicationContextRunner envRunner = new ApplicationContextRunner()
            .withUserConfiguration(ConditionFixtures.EnvConfig.class);

    @Test
    @DisplayName("dev profile 下只装配声明 dev 的 Bean")
    void devProfile() {
        envRunner.withPropertyValues("spring.profiles.active=dev").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean("devOnly");
            assertThat(context).doesNotHaveBean("notDev");
            assertThat(context).hasBean("anyEnv");
        });
    }

    @Test
    @DisplayName("prod profile 下只装配取反的那个 Bean")
    void prodProfile() {
        envRunner.withPropertyValues("spring.profiles.active=prod").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).doesNotHaveBean("devOnly");
            assertThat(context).hasBean("notDev");
        });
    }

    @Test
    @DisplayName("没有激活 profile 时无法判定环境，两类声明都放行")
    void noActiveProfileAllowsAll() {
        envRunner.run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean("devOnly");
            assertThat(context).hasBean("notDev");
        });
    }

    // ---------------------------------------------------------------- 属性条件

    private final ApplicationContextRunner propertyRunner = new ApplicationContextRunner()
            .withUserConfiguration(ConditionFixtures.PropertyConfig.class);

    @Test
    @DisplayName("EQ：属性值一致才装配")
    void eqMatchesValue() {
        propertyRunner.withPropertyValues("swak.test.eq=on").run(context -> {
            assertThat(context).hasNotFailed();
            assertThat(context).hasBean("eqWithValue");
        });
        propertyRunner.withPropertyValues("swak.test.eq=off").run(context ->
                assertThat(context).doesNotHaveBean("eqWithValue"));
    }

    @Test
    @DisplayName("EQ 未指定 havingValue 时：存在且不为 false 即装配")
    void eqWithoutHavingValue() {
        propertyRunner.withPropertyValues("swak.test.on=true").run(context ->
                assertThat(context).hasBean("eqWithoutValue"));
        propertyRunner.withPropertyValues("swak.test.on=false").run(context ->
                assertThat(context).doesNotHaveBean("eqWithoutValue"));
    }

    @Test
    @DisplayName("NE：指定值时取反，未指定值时要求非空")
    void neSemantics() {
        propertyRunner.withPropertyValues("swak.test.off=off").run(context ->
                assertThat(context).hasBean("neWithValue"));
        propertyRunner.withPropertyValues("swak.test.off=on").run(context ->
                assertThat(context).doesNotHaveBean("neWithValue"));

        propertyRunner.withPropertyValues("swak.test.ne=abc").run(context ->
                assertThat(context).hasBean("neWithoutValue"));
        propertyRunner.withPropertyValues("swak.test.ne=").run(context ->
                assertThat(context).doesNotHaveBean("neWithoutValue"));
    }

    @Test
    @DisplayName("IS_EMPTY / IS_NOT_EMPTY 按值是否为空判断")
    void emptinessSymbols() {
        propertyRunner.withPropertyValues("swak.test.blank=", "swak.test.text=hello").run(context -> {
            assertThat(context).hasBean("isEmpty");
            assertThat(context).hasBean("isNotEmpty");
        });
        propertyRunner.withPropertyValues("swak.test.blank=x", "swak.test.text=").run(context -> {
            assertThat(context).doesNotHaveBean("isEmpty");
            assertThat(context).doesNotHaveBean("isNotEmpty");
        });
    }

    @Test
    @DisplayName("属性缺失时：默认不装配，matchIfMissing 才装配")
    void missingProperty() {
        propertyRunner.run(context -> {
            assertThat(context).hasBean("missingAllowed");
            assertThat(context).doesNotHaveBean("eqWithValue");
            assertThat(context).doesNotHaveBean("isNotEmpty");
        });
    }

    // ---------------------------------------------------------------- 注解校验

    @Test
    @DisplayName("既没写 value 也没写 name 时启动即报错，避免条件静默失效")
    void nameRequired() {
        new ApplicationContextRunner().withUserConfiguration(ConditionFixtures.BrokenConfigs.NoNameConfig.class)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    @DisplayName("value 与 name 同时出现时启动即报错")
    void nameAndValueExclusive() {
        new ApplicationContextRunner().withUserConfiguration(ConditionFixtures.BrokenConfigs.NameAndValueConfig.class)
                .run(context -> assertThat(context).hasFailed());
    }

    // ---------------------------------------------------------------- 类过滤

    @Test
    @DisplayName("类名过滤：存在 / 不存在，空集合直接返回空")
    void classNameFilter() {
        String present = "java.lang.String";
        String missing = "com.acme.NotExists";
        java.util.Collection<String> names = Arrays.asList(present, missing);

        assertThat(ClassBeanFiltering.filter(names, ClassBeanFiltering.ClassNameFilter.PRESENT, null))
                .containsExactly(present);
        assertThat(ClassBeanFiltering.filter(names, ClassBeanFiltering.ClassNameFilter.MISSING, null))
                .containsExactly(missing);
        assertThat(ClassBeanFiltering.filter(Collections.emptyList(),
                ClassBeanFiltering.ClassNameFilter.PRESENT, null)).isEmpty();
    }

    @Test
    @DisplayName("没有 ApplicationContext 时用默认类加载器")
    void deduceClassLoader() {
        assertThat(ClassBeanFiltering.deduceClassLoader(null))
                .isSameAs(org.springframework.util.ClassUtils.getDefaultClassLoader());
    }

    @Test
    @DisplayName("带 ApplicationContext 的过滤等价于其类加载器")
    void filterWithContext() {
        new ApplicationContextRunner().run(context -> assertThat(ClassBeanFiltering.filter(context,
                Arrays.asList("java.lang.String", "com.acme.NotExists"),
                ClassBeanFiltering.ClassNameFilter.PRESENT)).containsExactly("java.lang.String"));
    }
}
