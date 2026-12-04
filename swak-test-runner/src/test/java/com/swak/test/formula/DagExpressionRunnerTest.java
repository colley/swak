package com.swak.test.formula;

import com.swak.formula.DagExpressionRunnerImpl;
import com.swak.formula.dag.FormulaData;
import com.swak.formula.exception.DagException;
import com.swak.formula.exception.FunctionTaskException;
import com.swak.formula.exception.FormulaRuntimeException;
import com.swak.formula.plugin.CircularFunctionPlugin;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.plugin.StringFunctionPlugin;
import com.swak.formula.reflect.FormulaPluginRegistry;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DAG 引擎端到端：公式里用 {@code #{name}} 声明依赖，由引擎排定执行顺序。
 * <p>
 * 注意 {@code #{...}} 只在函数实参位置生效（由 {@code VariableFunctionScript} 解析），
 * 所以这里统一写成 {@code abs("#{a}")} 形式。
 */
class DagExpressionRunnerTest {

    private final DagExpressionRunnerImpl runner = new DagExpressionRunnerImpl();

    @BeforeAll
    static void installPlugins() {
        FormulaPluginRegistry.getInstance().installPluginRegistry(MathFunctionPlugin.class,
                StringFunctionPlugin.class, CircularFunctionPlugin.class);
    }

    @AfterEach
    void tearDown() throws Exception {
        runner.close();
    }

    @Test
    @DisplayName("单依赖：后置公式引用前置结果")
    void singleDependency() {
        FormulaData a = new FormulaData("a", "", -5);
        FormulaData b = new FormulaData("b", "abs(\"#{a}\")", null);
        runner.run(new ArrayList<>(Arrays.asList(b, a)));

        assertThat(b.getValue()).isEqualTo(5.0d);
        // 公式结果回写到 FormulaData
        assertThat(a.getValue()).isEqualTo(-5);
    }

    @Test
    @DisplayName("多依赖：一个公式引用两个上游结果")
    void multipleDependencies() {
        FormulaData a = new FormulaData("a", "", 2);
        FormulaData b = new FormulaData("b", "avg(\"#{a}\",\"#{a}\")", 0);
        FormulaData c = new FormulaData("c", "avg(\"#{a}\",\"#{b}\")", null);
        runner.run(new ArrayList<>(Arrays.asList(c, b, a)));

        assertThat(b.getValue()).isEqualTo(2.0d);
        assertThat(c.getValue()).isEqualTo(2.0d);
    }

    @Test
    @DisplayName("明细下标任务：结果按行回填到数组")
    void indexedTask() {
        FormulaData header = new FormulaData("rate", "", 3);
        FormulaData row = new FormulaData("detail", 0, "abs(\"#{rate}\")", null);
        runner.run(new ArrayList<>(Arrays.asList(row, header)));

        assertThat(row.getValue()).isEqualTo(3.0);
    }

    @Test
    @DisplayName("自引用不建边：只执行一次，初值参与计算")
    void selfReferenceIgnored() {
        FormulaData a = new FormulaData("a", "abs(\"#{a}\")", -7);
        runner.run(new ArrayList<>(List.of(a)));

        assertThat(a.getValue()).isEqualTo(7.0d);
    }

    @Test
    @DisplayName("空脚本集合直接返回")
    void emptyList() {
        runner.run(new ArrayList<>());
    }

    @Test
    @DisplayName("公式里没有 #{...} 时不存在依赖边")
    void withoutVariableReference() {
        FormulaData a = new FormulaData("a", "abs(-2)", null);
        runner.run(new ArrayList<>(List.of(a)));

        assertThat(a.getValue()).isEqualTo(2.0d);
    }

    @Test
    @DisplayName("互相引用构成环时抛 DagException")
    void cycleDetected() {
        FormulaData a = new FormulaData("a", "abs(\"#{b}\")", null);
        FormulaData b = new FormulaData("b", "abs(\"#{a}\")", null);
        assertThatThrownBy(() -> runner.run(new ArrayList<>(Arrays.asList(a, b))))
                .isInstanceOf(DagException.class)
                .hasMessageContaining("cycle");
    }

    @Test
    @DisplayName("任务执行失败包装成 FunctionTaskException，保留原始消息与 cause")
    void failureWrappedWithTask() {
        FormulaData broken = new FormulaData("broken", "noSuchFunction(1)", null);
        assertThatThrownBy(() -> runner.run(new ArrayList<>(List.of(broken))))
                .isInstanceOf(FunctionTaskException.class)
                .hasMessageContaining("can not found method for function")
                .rootCause()
                .isInstanceOf(FormulaRuntimeException.class);
    }

    @Test
    @DisplayName("空公式文本不产生依赖变量")
    void blankFormulaHasNoVariables() {
        // 公式为 null：任务只回写初值，不参与依赖解析
        FormulaData a = new FormulaData("a", null, 42);
        runner.run(new ArrayList<>(List.of(a)));
        assertThat(a.getValue()).isEqualTo(42);
    }
}
