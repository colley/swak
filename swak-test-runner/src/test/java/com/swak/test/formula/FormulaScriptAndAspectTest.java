package com.swak.test.formula;

import com.swak.common.spi.SpiPriority;
import com.swak.formula.DagExpressionRunner;
import com.swak.formula.dag.FormulaData;
import com.swak.formula.dag.FormulaTask;
import com.swak.formula.entity.FormulaAround;
import com.swak.formula.entity.FormulaAroundCompile;
import com.swak.formula.entity.VariableContext;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.reflect.FormulaPluginRegistry;
import com.swak.formula.script.VariableFunctionScript;
import com.swak.formula.spi.SimpleFormulaCompileAspect;
import com.swak.formula.spi.SimpleFormulaRunAspect;
import groovy.lang.Binding;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

/**
 * 公式脚本基类与 SPI 切面的默认实现。
 */
class FormulaScriptAndAspectTest {

    @BeforeAll
    static void installPlugins() {
        FormulaPluginRegistry.getInstance().installPluginRegistry(MathFunctionPlugin.class);
    }

    @Test
    @DisplayName("BaseScript#run 是空实现，返回 null")
    void baseScriptRunReturnsNull() {
        assertThat(new VariableFunctionScript().run()).isNull();
    }

    @Test
    @DisplayName("绑定里没有的变量名按字面量返回（字符串免引号写法）")
    void missingPropertyFallsBackToLiteral() {
        VariableFunctionScript script = new VariableFunctionScript();
        script.setBinding(new Binding());
        assertThat(script.getProperty("someLiteral")).isEqualTo("someLiteral");
    }

    @Test
    @DisplayName("绑定里已有的变量按值返回")
    void boundPropertyReturnsValue() {
        VariableFunctionScript script = new VariableFunctionScript();
        Binding binding = new Binding();
        binding.setVariable("rate", 7);
        script.setBinding(binding);
        assertThat(script.getProperty("rate")).isEqualTo(7);
    }

    @Test
    @DisplayName("函数参数里的 #{NAME} 会被替换成绑定值")
    void variablePlaceholderResolved() {
        VariableFunctionScript script = new VariableFunctionScript();
        Binding binding = new Binding();
        binding.setVariable("STATE_CONTEXT", -5);
        script.setBinding(binding);

        assertThat(script.invokeMethod("abs", new Object[]{"#{STATE_CONTEXT}"})).isEqualTo(5.0d);
    }

    @Test
    @DisplayName("明细行引用明细列时按当前行取值")
    void detailVariableRewrittenToCurrentRow() {
        Binding binding = new Binding();
        binding.setVariable(DagExpressionRunner.BINDING_CURRENT_INDEX, 0);
        formulaDataDetailRow(binding);

        VariableFunctionScript script = new VariableFunctionScript();
        script.setBinding(binding);
        assertThat(script.invokeMethod("abs", new Object[]{"#{detail}"})).isEqualTo(7.0d);
    }

    @Test
    @DisplayName("非明细变量即使存在任务列表也不改写")
    void nonDetailVariableNotRewritten() {
        Binding binding = new Binding();
        binding.setVariable(DagExpressionRunner.BINDING_CURRENT_INDEX, 0);
        binding.setVariable(DagExpressionRunner.BINDING_TASKS,
                new ArrayList<>(List.of(
                        new FormulaTask(null, binding, new FormulaData("header", "", null)),
                        new FormulaTask(null, binding, new FormulaData("detail", 1, "", null)))));
        binding.setVariable("header", 3);
        // 若被错误改写成 header[0]，这里就取不到值
        VariableFunctionScript script = new VariableFunctionScript();
        script.setBinding(binding);
        assertThat(script.invokeMethod("abs", new Object[]{"#{header}"})).isEqualTo(3.0d);
    }

    @Test
    @DisplayName("绑定缺 _tasks 时变量解析不抛异常，按原值取")
    void missingTasksIgnored() {
        Binding binding = new Binding();
        binding.setVariable(DagExpressionRunner.BINDING_CURRENT_INDEX, 0);
        binding.setVariable("rate", 2);
        VariableFunctionScript script = new VariableFunctionScript();
        script.setBinding(binding);
        assertThat(script.invokeMethod("abs", new Object[]{"#{rate}"})).isEqualTo(2.0d);
    }

    @Test
    @DisplayName("取值失败时参数置 null，交由函数自身处理")
    void unresolvablePlaceholderBecomesNull() {
        Binding binding = new Binding();
        VariableFunctionScript script = new VariableFunctionScript();
        script.setBinding(binding);

        // 未绑定的变量取不到值：参数变 null，Groovy 侧调用 abs(null) 会失败，这里只验证取值环节
        assertThatCode(() -> script.invokeMethod("abs", new Object[]{"#{notBound}"}))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    @DisplayName("运行切面：beforeProcess 记开始时间，其余钩子只写日志")
    void simpleRunAspect() {
        SimpleFormulaRunAspect aspect = new SimpleFormulaRunAspect();
        VariableContext variableContext = new VariableContext();
        FormulaAround around = new FormulaAround().setScript("1+1").setBinding(new Binding());

        aspect.beforeProcess(variableContext, around);
        assertThat(around.getStartTime()).isNotNull();

        assertThatCode(() -> {
            aspect.afterProcess(variableContext, around);
            aspect.onSuccess(variableContext, around);
            aspect.onError(variableContext, around, new IllegalStateException("boom"));
        }).doesNotThrowAnyException();
        assertThat(aspect.priority()).isEqualTo(SpiPriority.SPI_PRIORITY * 10);
    }

    @Test
    @DisplayName("编译切面：beforeCompile 记开始时间，其余钩子只写日志")
    void simpleCompileAspect() {
        SimpleFormulaCompileAspect aspect = new SimpleFormulaCompileAspect();
        FormulaAroundCompile compile = new FormulaAroundCompile().setOriginalScript("avg(1,2)").setCompileScript("avg(1,2);");

        aspect.beforeCompile(compile);
        assertThat(compile.getStartTime()).isNotNull();

        assertThatCode(() -> {
            aspect.afterCompile(compile);
            aspect.onSuccess(compile);
            aspect.onError(compile, new IllegalStateException("boom"));
        }).doesNotThrowAnyException();
        assertThat(aspect.priority()).isEqualTo(SpiPriority.SPI_PRIORITY * 10);
    }

    private static void formulaDataDetailRow(Binding binding) {
        binding.setVariable(DagExpressionRunner.BINDING_TASKS,
                new ArrayList<>(List.of(new FormulaTask(null, binding, new FormulaData("detail", 1, "", null)))));
        binding.setVariable("detail[0]", 7);
    }
}
