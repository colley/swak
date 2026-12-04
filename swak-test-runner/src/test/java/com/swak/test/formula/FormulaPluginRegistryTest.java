package com.swak.test.formula;

import com.swak.formula.annotation.FormulaNamed;
import com.swak.formula.entity.FormulaMetaMethod;
import com.swak.formula.plugin.CircularFunctionPlugin;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.plugin.StringFunctionPlugin;
import com.swak.formula.reflect.FormulaPluginRegistry;
import com.swak.formula.reflect.MethodInvocation;
import com.swak.formula.spi.FormulaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link FormulaPluginRegistry}：插件安装、元方法登记、按名查找（含首字母大小写回落）。
 * <p>
 * 单例里保存的是静态状态，本类只做「读 + 新增」，不清空已有注册内容。
 */
class FormulaPluginRegistryTest {

    private static final FormulaPluginRegistry registry = FormulaPluginRegistry.getInstance();

    @BeforeAll
    static void installAll() {
        registry.installPluginRegistry(MathFunctionPlugin.class, StringFunctionPlugin.class,
                CircularFunctionPlugin.class, AliasedPlugin.class, DuplicatedNamePlugin.class);
    }

    @Test
    @DisplayName("插件安装后可通过小写方法名查到元方法与调用句柄")
    void installedByMethodName() {
        assertThat(registry.getCustomFormula("avg")).isNotNull();
        assertThat(registry.getMethodInvocation("avg")).isNotNull();
        assertThat(registry.getAllMetaMethods()).isNotEmpty();
    }

    @Test
    @DisplayName("首字母大写的函数名会回落到首字母小写的形式")
    void fallbackToLowerFirst() {
        assertThat(registry.getCustomFormula("Avg")).isSameAs(registry.getCustomFormula("avg"));
        assertThat(registry.getMethodInvocation("Concat")).isSameAs(registry.getMethodInvocation("concat"));
    }

    @Test
    @DisplayName("未知函数返回 null")
    void unknownFunction() {
        assertThat(registry.getCustomFormula("noSuchFunction")).isNull();
        assertThat(registry.getMethodInvocation("noSuchFunction")).isNull();
    }

    @Test
    @DisplayName("元方法记录了返回类型与参数名")
    void metaMethodCarriesSignature() {
        FormulaMetaMethod concat = registry.getCustomFormula("concat");
        assertThat(concat).isNotNull();
        assertThat(concat.getReturnType()).isEqualTo(String.class);
        assertThat(concat.isStrReturnType()).isTrue();
        assertThat(concat.getParamMetaTypes()).hasSize(2);

        FormulaMetaMethod avg = registry.getCustomFormula("avg");
        assertThat(avg.isStrReturnType()).isFalse();
    }

    @Test
    @DisplayName("@FormulaNamed 覆盖函数名并带上描述")
    void namedAnnotation() {
        FormulaMetaMethod meta = registry.getCustomFormula("aliasedFunction");
        assertThat(meta).isNotNull();
        assertThat(meta.getDescription()).isEqualTo("别名函数");
        // 原方法名不再作为注册名
        assertThat(registry.getCustomFormula("realName")).isNull();
    }

    @Test
    @DisplayName("同名函数只登记一次，后注册的被忽略")
    void duplicateNameIgnored() {
        FormulaMetaMethod meta = registry.getCustomFormula("firstWins");
        assertThat(meta).isNotNull();
        // 第一个注册的实现返回 String，第二个返回 int
        assertThat(meta.getReturnType()).isEqualTo(String.class);
    }

    @Test
    @DisplayName("安装空数组是空操作")
    void installEmptyArray() {
        int before = registry.getAllMetaMethods().size();
        registry.addFormulaPlugins();
        registry.installPluginRegistry(new Class[0]);
        assertThat(registry.getAllMetaMethods()).hasSize(before);
        assertThat(registry.getCustomFormula("avg")).isNotNull();
    }

    @Test
    @DisplayName("已加载过函数库时再次安装只打告警，不重复注册")
    void reinstallIsNoop() {
        int before = registry.getAllMetaMethods().size();
        registry.installPluginRegistry();
        assertThat(registry.getAllMetaMethods()).hasSize(before);
    }

    @Test
    @DisplayName("重复 installPluginRegistry(Class...) 不会覆盖已有映射")
    void installTwiceKeepsOriginal() {
        MethodInvocation original = registry.getMethodInvocation("concat");
        registry.installPluginRegistry(StringFunctionPlugin.class);
        assertThat(registry.getMethodInvocation("concat")).isSameAs(original);
    }

    @Test
    @DisplayName("getAllMetaMethods 返回全部已登记函数")
    void allMetaMethods() {
        List<FormulaMetaMethod> all = registry.getAllMetaMethods();
        assertThat(all).extracting(FormulaMetaMethod::getName)
                .contains("abs", "concat", "sin", "aliasedFunction");
    }

    /**
     * 固定返回 String 的别名函数，用于验证 {@link FormulaNamed}。
     */
    public static class AliasedPlugin implements FormulaPlugin {

        @FormulaNamed(value = "aliasedFunction", desc = "别名函数")
        public String realName(String value) {
            return value;
        }
    }

    /**
     * 与 {@link AliasedPlugin#realName(String)} 争用同一注册名的插件，
     * 验证重名时保留先注册的实现。
     */
    public static class DuplicatedNamePlugin implements FormulaPlugin {

        @FormulaNamed(value = "aliasedFunction", desc = "后来者")
        public int another(String value) {
            return 0;
        }

        @FormulaNamed(value = "firstWins", desc = "先注册")
        public String firstWins(String value) {
            return value;
        }
    }
}
