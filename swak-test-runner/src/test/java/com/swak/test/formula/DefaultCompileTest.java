package com.swak.test.formula;

import com.swak.formula.entity.CompileExpression;
import com.swak.formula.entity.FormulaExpression;
import com.swak.formula.entity.FormulaFunctionParam;
import com.swak.formula.executor.DefaultCompile;
import com.swak.formula.plugin.CircularFunctionPlugin;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.plugin.StringFunctionPlugin;
import com.swak.formula.reflect.FormulaPluginRegistry;
import com.swak.formula.spi.FormulaPlugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link DefaultCompile}：脚本预处理、函数重写、mock 替换与变量前缀转换。
 */
class DefaultCompileTest {

    private final DefaultCompile compile = new DefaultCompile();

    @BeforeAll
    static void installPlugins() {
        FormulaPluginRegistry.getInstance().installPluginRegistry(MathFunctionPlugin.class,
                StringFunctionPlugin.class, CircularFunctionPlugin.class, FixtureEventPlugin.class);
    }

    @Test
    @DisplayName("空脚本直接返回 EMPTY，不产生编译对象")
    void emptyLogic() throws Exception {
        assertThat(compile.compile(null)).isSameAs(FormulaExpression.EMPTY);
        assertThat(compile.compile("")).isSameAs(FormulaExpression.EMPTY);
    }

    @Test
    @DisplayName("已知函数被规范化为 函数名(参数) 并记录关联函数")
    void rewriteKnownFunction() throws Exception {
        CompileExpression expression = compile.compile("avg(1,2,3)");
        assertThat(expression.getCompileScript()).isEqualTo("avg(1,2,3);\n");
        assertThat(expression.getOriginalScript()).isEqualTo("avg(1,2,3)");
        assertThat(expression.getRelatedFunctions()).hasSize(1);
        FormulaFunctionParam param = expression.getRelatedFunctions().get(0);
        assertThat(param.getFunctionName()).isEqualTo("avg");
        assertThat(param.getFunctionParams()).containsExactly("1", "2", "3");
        assertThat(expression.getVariables()).isEmpty();
    }

    @Test
    @DisplayName("带 # 前缀的自定义函数规范化成首字母大写形式")
    void customFunctionWithHashPrefix() throws Exception {
        CompileExpression expression = compile.compile("#getEventParameter(6549,'www')");
        assertThat(expression.getCompileScript()).isEqualTo("GetEventParameter(6549,'www');\n");
    }

    @Test
    @DisplayName("带空格的参数会被 trim")
    void trimParameters() throws Exception {
        CompileExpression expression = compile.compile("avg( 1 , 2 , 3 )");
        assertThat(expression.getRelatedFunctions().get(0).getFunctionParams())
                .containsExactly("1", "2", "3");
    }

    @Test
    @DisplayName("未知函数脚本原样保留（仍会被记入 relatedFunctions，该字段目前没有消费方）")
    void unknownFunctionKept() throws Exception {
        CompileExpression expression = compile.compile("noSuchFunction(1,2)");
        assertThat(expression.getCompileScript()).isEqualTo("noSuchFunction(1,2);\n");
        assertThat(expression.getRelatedFunctions())
                .extracting(FormulaFunctionParam::getFunctionName)
                .containsExactly("noSuchFunction");
    }

    @Test
    @DisplayName("无参函数原样保留")
    void noArgFunctionKept() throws Exception {
        CompileExpression expression = compile.compile("noArgFunction()");
        assertThat(expression.getCompileScript()).isEqualTo("noArgFunction();\n");
    }

    @Test
    @DisplayName("mock 数据命中数值函数时直接替换成字面量")
    void mockNumericReplacement() throws Exception {
        Map<String, String> mock = new HashMap<>();
        mock.put("#avg(1,2,3)", "99.5");
        CompileExpression expression = compile.compile("avg(1,2,3)", mock);
        assertThat(expression.getCompileScript()).isEqualTo("99.5;\n");
    }

    @Test
    @DisplayName("mock 数据命中字符串函数时补引号")
    void mockStringReplacement() throws Exception {
        Map<String, String> mock = new HashMap<>();
        mock.put("#concat(a,b)", "ab-mock");
        CompileExpression expression = compile.compile("concat(a,b)", mock);
        assertThat(expression.getCompileScript()).isEqualTo("'ab-mock';\n");
    }

    @Test
    @DisplayName("mock key 不带 # 前缀同样命中")
    void mockKeyWithoutHash() throws Exception {
        Map<String, String> mock = new HashMap<>();
        mock.put("avg(1,2,3)", "1.0");
        CompileExpression expression = compile.compile("avg(1,2,3)", mock);
        assertThat(expression.getCompileScript()).isEqualTo("1.0;\n");
    }

    @Test
    @DisplayName("多行脚本按行拼接，每段以分号结尾")
    void multiLineScript() throws Exception {
        CompileExpression expression = compile.compile("avg(1,2)\nmax(1,2)");
        assertThat(expression.getCompileScript()).isEqualTo("avg(1,2);\nmax(1,2);\n");
    }

    @Test
    @DisplayName("同一行用分号分隔的多个语句各自补分号")
    void semicolonSeparatedStatements() throws Exception {
        CompileExpression expression = compile.compile("abs(-1);sqrt(9)");
        assertThat(expression.getCompileScript()).isEqualTo("abs(-1);sqrt(9);\n");
    }

    @Test
    @DisplayName("以左花括号结尾的片段不追加分号")
    void blockOpeningKeepsBraceOnly() throws Exception {
        CompileExpression expression = compile.compile("if(true){");
        assertThat(expression.getCompileScript()).isEqualTo("if(true){\n");
    }

    @Test
    @DisplayName("@current 与 @ 前缀分别转换为 VAR_CURRENT 与 var_ 前缀")
    void variablePrefixRewrite() throws Exception {
        CompileExpression expression = compile.compile("@a+@current");
        assertThat(expression.getCompileScript()).isEqualTo("var_a+VAR_CURRENT;\n");
    }

    @Test
    @DisplayName("formatVariables 对 null 输入返回空列表且不改写")
    void formatVariablesWithoutFunctions() {
        List<FormulaFunctionParam> related = new ArrayList<>();
        assertThat(compile.formatVariables("1+2", new HashMap<>(), related)).isEqualTo("1+2");
        assertThat(related).isEmpty();
    }

    /**
     * 回归：mock 值里的 {@code $} / {@code \} 曾经被 {@code Matcher#appendReplacement}
     * 当作组引用或转义符处理，金额一类字面量会被悄悄改写甚至抛异常。
     */
    @Test
    @DisplayName("mock 值包含 $ 与反斜杠时按字面量保留")
    void mockValueWithSpecialCharsKeptLiteral() throws Exception {
        Map<String, String> mock = new HashMap<>();
        mock.put("#concat(a,b)", "$1");
        assertThat(compile.compile("concat(a,b)", mock).getCompileScript()).isEqualTo("'$1';\n");

        Map<String, String> backslash = new HashMap<>();
        backslash.put("#concat(a,b)", "C:\\temp");
        assertThat(compile.compile("concat(a,b)", backslash).getCompileScript())
                .isEqualTo("'C:\\temp';\n");
    }

    /**
     * 夹具：模拟带上下文参数的业务函数。
     */
    public static class FixtureEventPlugin implements FormulaPlugin {

        public String getEventParameter(Number value, String name) {
            return name + value;
        }

        public String noArgFunction() {
            return "fixed";
        }
    }
}
