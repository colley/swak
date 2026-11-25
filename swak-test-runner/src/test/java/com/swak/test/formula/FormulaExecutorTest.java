package com.swak.test.formula;

import com.swak.common.dto.Response;
import com.swak.formula.ExpressionRunnerImpl;
import com.swak.formula.common.Constant;
import com.swak.formula.dag.FormulaData;
import com.swak.formula.entity.FormulaExpression;
import com.swak.formula.entity.SimulationResult;
import com.swak.formula.entity.VariableContext;
import com.swak.formula.entity.VirtualSimulationCmd;
import com.swak.formula.executor.CompileComposite;
import com.swak.formula.executor.DagFormulaExecutor;
import com.swak.formula.executor.DefaultFormulaExecutor;
import com.swak.formula.executor.FormulaExecutor;
import com.swak.formula.executor.FormulaSimulation;
import com.swak.formula.executor.VirtualSimulation;
import com.swak.formula.plugin.CircularFunctionPlugin;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.plugin.StringFunctionPlugin;
import com.swak.formula.reflect.FormulaPluginRegistry;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 执行器门面：编译 → 执行 → 结果转换，外加 VirtualSimulation 的三条错误分支。
 */
class FormulaExecutorTest {

    private static DefaultFormulaExecutor executor;

    @BeforeAll
    static void setUp() {
        FormulaPluginRegistry.getInstance().installPluginRegistry(MathFunctionPlugin.class,
                StringFunctionPlugin.class, CircularFunctionPlugin.class);
        executor = new DefaultFormulaExecutor();
    }

    @AfterAll
    static void tearDown() throws Exception {
        executor.close();
    }

    @Test
    @DisplayName("单例来自 DefaultFormulaExecutor")
    void singleton() {
        assertThat(FormulaExecutor.getInstance()).isInstanceOf(DefaultFormulaExecutor.class);
        assertThat(FormulaExecutor.getInstance()).isSameAs(FormulaExecutor.getInstance());
        assertThat(FormulaSimulation.getInstance()).isInstanceOf(VirtualSimulation.class);
    }

    @Test
    @DisplayName("编译后再执行，结果按 clazz 转换")
    void compileThenExecute() throws Exception {
        FormulaExpression expression = executor.compile("avg(1,2,3)");
        assertThat(expression.getCompileScript()).isNotNull();

        assertThat(executor.<Double>execute(expression, new VariableContext())).isEqualTo(2.0d);
        assertThat(executor.execute(expression, new VariableContext(), String.class)).isEqualTo("2.0");
    }

    @Test
    @DisplayName("直接按脚本执行，变量从上下文绑定")
    void executeScriptWithVariables() throws Exception {
        VariableContext context = new VariableContext();
        context.setVariable("rate", -4);
        assertThat(executor.<Double>execute("abs(\"#{rate}\")", context)).isEqualTo(4.0d);
    }

    @Test
    @DisplayName("执行后把绑定结果回写到 FormulaVariable")
    void resultBackfilled() throws Exception {
        VariableContext context = new VariableContext();
        context.setVariable("rate", 9);
        executor.execute("abs(\"#{rate}\")", context);
        assertThat(context.getResult()).containsKey("rate");
    }

    @Test
    @DisplayName("STATE_CONTEXT 会被放进绑定上下文")
    void stateContextBound() throws Exception {
        VariableContext context = new VariableContext();
        Map<String, Object> state = new HashMap<>();
        state.put("biz", "cmp");
        context.addStateContext(state);

        executor.execute("abs(-1)", context);
        assertThat(context.getStateContext()).containsEntry("biz", "cmp");
        assertThat(context.getStateContext().getString("biz")).isEqualTo("cmp");
    }

    @Test
    @DisplayName("编译 null 脚本得到 EMPTY，执行返回 null")
    void nullLogicCompilesToEmpty() throws Exception {
        FormulaExpression expression = executor.compile((String) null);
        assertThat(expression).isSameAs(FormulaExpression.EMPTY);
        assertThat(executor.<Object>execute(expression, new VariableContext())).isNull();
    }

    @Test
    @DisplayName("转换失败时抛 FormulaRuntimeException")
    void convertFailure() throws Exception {
        VariableContext context = new VariableContext();
        context.setVariable("text", "not-a-number");
        org.assertj.core.api.Assertions.assertThatThrownBy(
                        () -> executor.execute("concat(\"#{text}\",\"x\")", context, Integer.class))
                .isInstanceOf(com.swak.formula.exception.FormulaRuntimeException.class);
    }

    @Test
    @DisplayName("CompileComposite.matchFunction 以首字母大写作为自定义函数判据")
    void matchFunction() {
        CompileComposite composite = new CompileComposite(new ExpressionRunnerImpl());
        assertThat(composite.matchFunction("Avg")).isTrue();
        assertThat(composite.matchFunction("avg")).isFalse();
    }

    @Test
    @DisplayName("DagFormulaExecutor 批量执行任务")
    void dagExecutor() {
        DagFormulaExecutor dagExecutor = new DagFormulaExecutor();
        FormulaData a = new FormulaData("a", "", 5);
        FormulaData b = new FormulaData("b", "abs(\"#{a}\")", null);
        dagExecutor.run(List.of(a, b));
        assertThat(b.getValue()).isEqualTo(5.0d);
    }

    // ------------------------------------------------------- VirtualSimulation

    @Test
    @DisplayName("模拟成功：返回结果、脚本与参数快照")
    void simulationSuccess() {
        VirtualSimulationCmd cmd = new VirtualSimulationCmd();
        cmd.setLogicFormula("avg(1,2,3)");

        Response<SimulationResult> response = FormulaSimulation.getInstance().simulation(cmd);
        assertThat(response.isSuccess()).isTrue();
        SimulationResult result = response.getData();
        assertThat(result.getResult()).isEqualTo(2.0d);
        assertThat(result.getScript()).isNotNull();
        assertThat(result.getParamValues()).isNotNull();
    }

    @Test
    @DisplayName("模拟时 mock 数据参与替换")
    void simulationWithMockData() {
        VirtualSimulationCmd cmd = new VirtualSimulationCmd();
        cmd.setLogicFormula("avg(1,2,3)");
        cmd.setMockData(Map.of("#avg(1,2,3)", "42.0"));

        Response<SimulationResult> response = new VirtualSimulation().simulation(cmd);
        assertThat(response.isSuccess()).isTrue();
        // mock 数据替换进来的是字面量，Groovy 按 BigDecimal 求值
        assertThat(((Number) response.getData().getResult()).doubleValue()).isEqualTo(42.0d);
    }

    @Test
    @DisplayName("模拟编译失败：返回失败响应并回填原始脚本")
    void simulationCompileError() {
        VirtualSimulationCmd cmd = new VirtualSimulationCmd();
        cmd.setLogicFormula("avg(1,2,3");

        Response<SimulationResult> response = FormulaSimulation.getInstance().simulation(cmd);
        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getData().getScript()).isEqualTo("avg(1,2,3");
    }

    @Test
    @DisplayName("模拟运行失败：返回失败响应")
    void simulationRuntimeError() {
        VirtualSimulationCmd cmd = new VirtualSimulationCmd();
        cmd.setLogicFormula("noSuchFunction(1)");

        Response<SimulationResult> response = FormulaSimulation.getInstance().simulation(cmd);
        assertThat(response.isSuccess()).isFalse();
        assertThat(response.getData().getScript()).isNotNull();
    }

    @Test
    @DisplayName("常量名与 STATE_CONTEXT 键保持一致")
    void constantNames() {
        assertThat(Constant.STATE_CONTEXT).isEqualTo("STATE_CONTEXT");
        assertThat(Constant.CURRENT_VAR_NAME).isEqualTo("VAR_CURRENT");
    }
}
