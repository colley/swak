package com.swak.test.common.util;

import com.swak.common.exception.ArgumentException;
import com.swak.common.util.ReflectionKit;
import io.gitee.swak.fixture.reflect.ReflectFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link ReflectionKit} 覆盖：字段清单（含父类合并、同名覆盖、静态/transient 过滤）、
 * 字段取值、父类泛型解析。
 */
@DisplayName("ReflectionKit 字段与泛型反射")
class ReflectionKitTest {

    @Test
    @DisplayName("getFieldList 合并父类字段，子类同名属性优先，静态与 transient 被过滤")
    void fieldList() {
        List<Field> fields = ReflectionKit.getFieldList(ReflectFixtures.Child.class);
        List<String> names = fields.stream().map(Field::getName).toList();

        assertThat(names).containsExactly("own", "overridden", "inherited");
        assertThat(names).doesNotContain("CHILD_STATIC", "PARENT_STATIC", "childTransient", "parentTransient");
    }

    @Test
    @DisplayName("同名属性取子类声明，不是父类那份")
    void fieldListOverrideWins() {
        Map<String, Field> map = ReflectionKit.getFieldMap(ReflectFixtures.Child.class);

        assertThat(map.get("overridden").getDeclaringClass()).isEqualTo(ReflectFixtures.Child.class);
        assertThat(map.get("inherited").getDeclaringClass()).isEqualTo(ReflectFixtures.Parent.class);
    }

    @Test
    @DisplayName("getFieldMap / getFieldList 对 null 与无字段类型返回空集合")
    void fieldListEdgeCases() {
        assertThat(ReflectionKit.getFieldList(null)).isEmpty();
        assertThat(ReflectionKit.getFieldMap(null)).isEmpty();
        assertThat(ReflectionKit.getFieldList(Object.class)).isEmpty();
    }

    @Test
    @DisplayName("getFieldList 结果按 class 缓存，重复调用返回同一实例内容")
    void fieldListCached() {
        List<Field> first = ReflectionKit.getFieldList(ReflectFixtures.Child.class);
        List<Field> second = ReflectionKit.getFieldList(ReflectFixtures.Child.class);

        assertThat(first).isSameAs(second);
    }

    @Test
    @DisplayName("getFieldValue 读私有字段，兼容父类字段与同名覆盖")
    void getFieldValue() {
        ReflectFixtures.Child child = new ReflectFixtures.Child();

        assertThat(ReflectionKit.getFieldValue(child, "own")).isEqualTo("child");
        assertThat(ReflectionKit.getFieldValue(child, "overridden")).isEqualTo("child-version");
        assertThat(ReflectionKit.getFieldValue(child, "inherited")).isEqualTo("parent");
    }

    @Test
    @DisplayName("getFieldValue 字段不存在时抛 ArgumentException 并带上类名与字段名")
    void getFieldValueMissing() {
        assertThatThrownBy(() -> ReflectionKit.getFieldValue(new ReflectFixtures.Child(), "nope"))
                .isInstanceOf(ArgumentException.class)
                .hasMessageContaining("NoSuchField")
                .hasMessageContaining("Child")
                .hasMessageContaining("nope");
    }

    @Test
    @DisplayName("getSuperClassGenericType 解析父类泛型实参")
    void superClassGenericType() {
        assertThat(ReflectionKit.getSuperClassGenericType(ReflectFixtures.StringHolder.class, 0))
                .isEqualTo(String.class);
    }

    @Test
    @DisplayName("父类泛型非 Class（如 Map<String,List<String>>）或下标越界时返回 Object.class")
    void superClassGenericTypeFallback() {
        assertThat(ReflectionKit.getSuperClassGenericType(ReflectFixtures.MapHolder.class, 0))
                .isEqualTo(Object.class);
        assertThat(ReflectionKit.getSuperClassGenericType(ReflectFixtures.StringHolder.class, 3))
                .isEqualTo(Object.class);
        assertThat(ReflectionKit.getSuperClassGenericType(ReflectFixtures.StringHolder.class, -1))
                .isEqualTo(Object.class);
    }

    @Test
    @DisplayName("父类不是 ParameterizedType 时返回 Object.class")
    void superClassNotParameterized() {
        assertThat(ReflectionKit.getSuperClassGenericType(ReflectFixtures.NoGenericBase.class, 0))
                .isEqualTo(Object.class);
    }

    @Test
    @DisplayName("excludeOverrideSuperField：父类字段不与子类重名时追加到尾部")
    void excludeOverrideSuperField() {
        Field[] childFields = ReflectFixtures.Child.class.getDeclaredFields();
        List<Field> parentFields = List.of(ReflectFixtures.Parent.class.getDeclaredFields());

        Map<String, Field> merged = ReflectionKit.excludeOverrideSuperField(childFields, parentFields);

        assertThat(merged).containsKeys("own", "overridden", "inherited", "PARENT_STATIC");
        assertThat(merged.get("overridden").getDeclaringClass()).isEqualTo(ReflectFixtures.Child.class);
    }

    @Test
    @DisplayName("setMethodCapitalize 仅做首字母大写拼接")
    void setMethodCapitalize() {
        assertThat(ReflectionKit.setMethodCapitalize(null, "name")).isEqualTo("setName");
    }
}
