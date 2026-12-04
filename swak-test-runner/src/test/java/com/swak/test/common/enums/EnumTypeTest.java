package com.swak.test.common.enums;

import com.swak.common.enums.EnumType;
import com.swak.common.i18n.I18nDict;
import io.gitee.swak.fixture.enums.DemoStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link EnumType} 的默认实现 + 4 个静态查找方法。
 * <p>注意：{@code I18nDict} 的 MessageSource 是静态的，任何加载了
 * {@code SwakAutoConfiguration} 的测试上下文都会把它设上。为了断言可复现，
 * 这里在每个用例前清空，让 i18n 取值回落到 {@code defaultMessage}。</p>
 */
@DisplayName("EnumType 字典行为")
class EnumTypeTest {

    @BeforeEach
    void clearMessageSource() {
        I18nDict.setMessageSource(null);
    }

    @Test
    @DisplayName("基本取值与三个默认实现")
    void basicAccessors() {
        assertThat(DemoStatusEnum.ENABLED.getValue()).isEqualTo("1");
        assertThat(DemoStatusEnum.ENABLED.getName()).isEqualTo("启用");
        assertThat(DemoStatusEnum.ENABLED.category()).isEqualTo("sys");
        assertThat(DemoStatusEnum.ENABLED.order()).isEqualTo(2);
        assertThat(DemoStatusEnum.SECRET.isHidden()).isTrue();

        // getAlias 默认空串
        assertThat(DemoStatusEnum.ENABLED.getAlias()).isEmpty();
        // fallback 就是 name
        assertThat(DemoStatusEnum.ENABLED.fallback()).isEqualTo("启用");
    }

    @Test
    @DisplayName("eq 支持字符串与 Integer，Integer 为 null 时短路成 false")
    void eq() {
        assertThat(DemoStatusEnum.ENABLED.eq("1")).isTrue();
        assertThat(DemoStatusEnum.ENABLED.eq("0")).isFalse();
        assertThat(DemoStatusEnum.ENABLED.eq(Integer.valueOf(1))).isTrue();
        assertThat(DemoStatusEnum.ENABLED.eq((Integer) null)).isFalse();
    }

    @Test
    @DisplayName("filter 按名称精确匹配，两端空白被忽略")
    void filter() {
        assertThat(DemoStatusEnum.ENABLED.filter("启用")).isTrue();
        assertThat(DemoStatusEnum.ENABLED.filter("  启用  ")).isTrue();
        assertThat(DemoStatusEnum.ENABLED.filter("停用")).isFalse();
        assertThat(DemoStatusEnum.ENABLED.filter(null)).isFalse();
    }

    @Test
    @DisplayName("没有 MessageSource 时 i18n 取值回落到 name / alias")
    void i18nWithoutMessageSource() {
        assertThat(DemoStatusEnum.ENABLED.getI18nName()).isEqualTo("启用");
        assertThat(DemoStatusEnum.ENABLED.getI18nName("ignored")).isEqualTo("启用");
        assertThat(DemoStatusEnum.ENABLED.getI18nAlias()).isEmpty();
        assertThat(DemoStatusEnum.ENABLED.getI18nAlias("ignored")).isEmpty();
    }

    @Test
    @DisplayName("getEnum：按 code 精确匹配，未命中返回 null")
    void getEnum() {
        assertThat(EnumType.getEnum("1", DemoStatusEnum.class)).isSameAs(DemoStatusEnum.ENABLED);
        assertThat(EnumType.getEnum("9", DemoStatusEnum.class)).isSameAs(DemoStatusEnum.SECRET);
        assertThat(EnumType.getEnum("404", DemoStatusEnum.class)).isNull();
        assertThat(EnumType.getEnum((String) null, DemoStatusEnum.class)).isNull();
    }

    @Test
    @DisplayName("getEnumFun：命中后做二次处理，未命中返回 null")
    void getEnumFun() {
        assertThat(EnumType.getEnumFun("1", DemoStatusEnum.class, EnumType::getName)).isEqualTo("启用");
        assertThat(EnumType.getEnumFun("404", DemoStatusEnum.class, EnumType::getName)).isNull();
    }

    @Test
    @DisplayName("getEnum(predicate)：返回第一个命中项")
    void getEnumByPredicate() {
        assertThat(EnumType.getEnum(e -> e.order() > 3, DemoStatusEnum.class))
                .isSameAs(DemoStatusEnum.SECRET);
        assertThat(EnumType.getEnum(e -> e.order() > 100, DemoStatusEnum.class)).isNull();
    }

    @Test
    @DisplayName("getEnumFun(predicate)：命中后做二次处理")
    void getEnumFunByPredicate() {
        assertThat(EnumType.getEnumFun(e -> e.isHidden(), DemoStatusEnum.class, EnumType::getName))
                .isEqualTo("隐藏项");
        assertThat(EnumType.getEnumFun(e -> false, DemoStatusEnum.class, EnumType::getName)).isNull();
    }

    @Test
    @DisplayName("getEnums / getEnumsFun 保留枚举声明顺序")
    void getEnums() {
        List<DemoStatusEnum> tail = EnumType.getEnums(e -> e.order() > 2, DemoStatusEnum.class);
        assertThat(tail).containsExactly(DemoStatusEnum.NO_NAME, DemoStatusEnum.SECRET);

        List<String> names = EnumType.getEnumsFun(e -> e.order() > 2, DemoStatusEnum.class,
                EnumType::getName);
        assertThat(names).containsExactly("", "隐藏项");
    }

    @Test
    @DisplayName("非枚举实现走 MessageFormat 分支，且不参与 locale 翻译")
    void nonEnumImplementation() {
        PlainType plain = new PlainType("v1", "hi {0}");

        assertThat(plain.isHidden()).isFalse();
        assertThat(plain.order()).isZero();
        assertThat(plain.category()).isEmpty();
        assertThat(plain.getAlias()).isEmpty();
        assertThat(plain.fallback()).isEqualTo("hi {0}");

        // 无参不格式化
        assertThat(plain.getI18nName()).isEqualTo("hi {0}");
        // 有参走 MessageFormat
        assertThat(plain.getI18nName("swak")).isEqualTo("hi swak");
        assertThat(plain.getI18nAlias("swak")).isEmpty();

        assertThat(plain.eq("v1")).isTrue();
        // 名称命中直接为真；不命中且不是枚举则无从查字典，返回 false
        assertThat(plain.filter("hi {0}")).isTrue();
        assertThat(plain.filter("other")).isFalse();
    }

    /**
     * 不走枚举的实现，用来覆盖 {@code !(this instanceof Enum)} 的分支。
     */
    private static final class PlainType implements EnumType {

        private final String value;

        private final String name;

        private PlainType(String value, String name) {
            this.value = value;
            this.name = name;
        }

        @Override
        public String getValue() {
            return value;
        }

        @Override
        public String getName() {
            return name;
        }
    }
}
