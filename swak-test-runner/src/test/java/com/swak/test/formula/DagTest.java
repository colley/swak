package com.swak.test.formula;

import com.google.common.graph.Graph;
import com.google.common.graph.GraphBuilder;
import com.google.common.graph.MutableGraph;
import com.swak.formula.ExpressionRunner;
import com.swak.formula.dag.Dag;
import com.swak.formula.dag.FormulaData;
import com.swak.formula.dag.FormulaTask;
import com.swak.formula.entity.FormulaExpression;
import com.swak.formula.exception.DagException;
import groovy.lang.Binding;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * DAG 调度与任务执行的纯结构用例：不加载 Groovy，用桩 {@link ExpressionRunner} 驱动。
 */
class DagTest {

    /** 按脚本查表的桩运行器：脚本命中返回对应值，未命中返回 {@code fallback}。 */
    static class StubRunner implements ExpressionRunner {

        private final Map<String, Object> results = new HashMap<>();

        private Object fallback;

        StubRunner with(String script, Object value) {
            results.put(script, value);
            return this;
        }

        StubRunner fallback(Object value) {
            this.fallback = value;
            return this;
        }

        @Override
        public FormulaExpression parseClass(String expression) {
            FormulaExpression formulaExpression = new FormulaExpression();
            formulaExpression.setCompileScript(expression);
            return formulaExpression;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T run(String scriptText) {
            return (T) results.getOrDefault(scriptText, fallback);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T run(String scriptText, Binding binding) {
            return (T) results.getOrDefault(scriptText, fallback);
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T run(FormulaExpression formulaExpression, Binding binding) {
            return (T) results.getOrDefault(formulaExpression.getCompileScript(), fallback);
        }
    }

    private static FormulaTask task(ExpressionRunner runner, FormulaData data) {
        return new FormulaTask(runner, new Binding(), data);
    }

    // ---------------------------------------------------------------- Dag

    @Test
    @DisplayName("无向图不能构造 DAG")
    void undirectedRejected() {
        Graph<FormulaTask> graph = GraphBuilder.undirected().build();
        assertThatThrownBy(() -> Dag.of(graph))
                .isInstanceOf(DagException.class)
                .hasMessageContaining("directed");
    }

    @Test
    @DisplayName("存在环的图不能构造 DAG")
    void cyclicRejected() {
        FormulaTask a = task(null, new FormulaData("a", "", null));
        FormulaTask b = task(null, new FormulaData("b", "", null));
        MutableGraph<FormulaTask> graph = GraphBuilder.directed().build();
        graph.putEdge(a, b);
        graph.putEdge(b, a);
        assertThatThrownBy(() -> Dag.of(graph))
                .isInstanceOf(DagException.class)
                .hasMessageContaining("cycle");
    }

    @Test
    @DisplayName("按依赖顺序出队：只有前驱全部完成，后继才可取出")
    void scheduleByDependency() {
        StubRunner runner = new StubRunner();
        FormulaTask a = task(runner, new FormulaData("a", "", 1));
        FormulaTask b = task(runner, new FormulaData("b", "", 2));
        FormulaTask c = task(runner, new FormulaData("c", "", 3));

        MutableGraph<FormulaTask> graph = GraphBuilder.directed().build();
        graph.putEdge(a, c);
        graph.putEdge(b, c);
        Dag dag = Dag.of(graph);
        assertThat(dag.hasTasks()).isTrue();

        // a、b 无依赖，c 需要等待
        FormulaTask first = dag.nextTask();
        FormulaTask second = dag.nextTask();
        assertThat(first).isIn(a, b);
        assertThat(second).isIn(a, b).isNotEqualTo(first);
        // c 仍被阻塞
        assertThat(dag.nextTask()).isNull();

        dag.notifyDone(first);
        assertThat(dag.nextTask()).isNull();
        dag.notifyDone(second);
        assertThat(dag.nextTask()).isEqualTo(c);

        // 全部取完
        assertThat(dag.nextTask()).isNull();
        assertThat(dag.hasTasks()).isFalse();
    }

    @Test
    @DisplayName("空图直接返回 null")
    void emptyGraph() {
        Dag dag = Dag.of(GraphBuilder.directed().<FormulaTask>build());
        assertThat(dag.hasTasks()).isFalse();
        assertThat(dag.nextTask()).isNull();
    }

    @Test
    @DisplayName("notifyDone 只解除对应任务，其它依赖保留")
    void notifyDoneOnlyRemovesItself() {
        FormulaTask a = task(null, new FormulaData("a", "", null));
        FormulaTask b = task(null, new FormulaData("b", "", null));
        FormulaTask c = task(null, new FormulaData("c", "", null));
        MutableGraph<FormulaTask> graph = GraphBuilder.directed().build();
        graph.putEdge(a, c);
        graph.putEdge(b, c);
        Dag dag = Dag.of(graph);

        dag.notifyDone(a);
        FormulaTask first = dag.nextTask();
        FormulaTask second = dag.nextTask();
        assertThat(first).isIn(a, b);
        assertThat(second).isIn(a, b).isNotEqualTo(first);
        // b 的依赖仍然挂着，c 此时仍不可取
        assertThat(dag.nextTask()).isNull();

        dag.notifyDone(b);
        assertThat(dag.nextTask()).isEqualTo(c);
    }

    // ---------------------------------------------------------- FormulaTask

    @Test
    @DisplayName("标量任务：初值先入上下文，再执行公式覆盖结果")
    void scalarTask() {
        StubRunner runner = new StubRunner().with("a+1", 11);
        Binding binding = new Binding();
        FormulaData data = new FormulaData("a", "a+1", 10);
        new FormulaTask(runner, binding, data).run();

        assertThat(binding.getVariable("a")).isEqualTo(11);
        assertThat(data.getValue()).isEqualTo(11);
    }

    @Test
    @DisplayName("标量任务：公式为空时保留初值")
    void scalarTaskWithoutFormula() {
        Binding binding = new Binding();
        FormulaData data = new FormulaData("a", "", 10);
        new FormulaTask(new StubRunner(), binding, data).run();

        assertThat(binding.getVariable("a")).isEqualTo(10);
        assertThat(data.getValue()).isEqualTo(10);
    }

    @Test
    @DisplayName("明细任务：结果写入数组对应下标")
    void indexedTaskWritesIntoArray() {
        StubRunner runner = new StubRunner().with("x*2", 6);
        Binding binding = new Binding();
        FormulaData data = new FormulaData("detail", 1, "x*2", 3);
        new FormulaTask(runner, binding, data).run();

        Object[] values = (Object[]) binding.getVariable("detail");
        assertThat(values).hasSize(2);
        assertThat(values[1]).isEqualTo(6);
        assertThat(binding.getVariable("detail[1]")).isEqualTo(6);
    }

    @Test
    @DisplayName("明细任务：已有数组不够长时自动扩容，且保留既有元素")
    void indexedTaskExpandsArray() {
        Binding binding = new Binding();
        binding.setVariable("detail", new Integer[]{1});
        FormulaData data = new FormulaData("detail", 3, "", 7);
        new FormulaTask(new StubRunner(), binding, data).run();

        Object[] values = (Object[]) binding.getVariable("detail");
        assertThat(values).hasSize(4);
        assertThat(values[0]).isEqualTo(1);
        assertThat(values[3]).isEqualTo(7);
    }

    @Test
    @DisplayName("明细任务：已有数组足够长时按下标覆盖")
    void indexedTaskReusesArray() {
        Binding binding = new Binding();
        binding.setVariable("detail", new Object[]{null, null, null});
        FormulaData data = new FormulaData("detail", 1, "", "v");
        new FormulaTask(new StubRunner(), binding, data).run();

        Object[] values = (Object[]) binding.getVariable("detail");
        assertThat(values).hasSize(3);
        assertThat(values[1]).isEqualTo("v");
    }

    @Test
    @DisplayName("明细任务：无需既有数组时按结果类型起数组，标量结果落 Object[]")
    void indexedTaskArrayTypeFollowsResult() {
        Binding binding = new Binding();
        FormulaData data = new FormulaData("detail", 0, "", "text");
        new FormulaTask(new StubRunner(), binding, data).run();

        Object[] values = (Object[]) binding.getVariable("detail");
        assertThat(values).hasSize(1);
        assertThat(values[0]).isEqualTo("text");
    }

    @Test
    @DisplayName("明细任务：数值结果起定长数值数组，避免逐行计算反复扩容")
    void indexedNumericTaskUsesNumericArray() {
        Binding binding = new Binding();
        FormulaData data = new FormulaData("detail", 0, "", 3);
        new FormulaTask(new StubRunner(), binding, data).run();

        Object values = binding.getVariable("detail");
        assertThat(values).isInstanceOf(Integer[].class);
    }

    @Test
    @DisplayName("明细任务：结果为空时也能建数组，不再 NPE")
    void indexedTaskWithNullResult() {
        Binding binding = new Binding();
        // 无公式、初值也是 null：曾经的实现会在 Array.newInstance(null) 上 NPE
        FormulaData data = new FormulaData("detail", 2, "", null);
        new FormulaTask(new StubRunner(), binding, data).run();

        Object[] values = (Object[]) binding.getVariable("detail");
        assertThat(values).hasSize(3);
        assertThat(values).containsOnlyNulls();
        assertThat(binding.getVariable("detail[2]")).isNull();
    }

    @Test
    @DisplayName("任务相等性由 FormulaData 的名称与下标决定")
    void equalityByIdentityOfData() {
        FormulaData data = new FormulaData("a", 0, "", null);
        FormulaTask one = new FormulaTask(null, new Binding(), data);
        FormulaTask another = new FormulaTask(null, new Binding(), new FormulaData("a", 0, "", null));
        FormulaTask differentIndex = new FormulaTask(null, new Binding(), new FormulaData("a", 1, "", null));
        FormulaTask differentName = new FormulaTask(null, new Binding(), new FormulaData("b", 0, "", null));

        assertThat(one).isEqualTo(another).hasSameHashCodeAs(another);
        assertThat(one).isNotEqualTo(differentIndex).isNotEqualTo(differentName);
        assertThat(one.getIndex()).isZero();
        assertThat(one.getName()).isEqualTo("a");
        assertThat(one.getFormula()).isEmpty();
    }
}
