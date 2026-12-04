package com.swak.test.common.exception;

import com.swak.common.enums.BasicErrCode;
import com.swak.common.exception.BizException;
import com.swak.common.exception.SwakExceptionUtil;
import com.swak.common.i18n.I18nMessageUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SwakExceptionUtil} 覆盖：各 throwException 重载、堆栈提取、根因与因果链名称。
 */
@DisplayName("SwakExceptionUtil 异常抛出与堆栈提取")
class SwakExceptionUtilTest {

    @BeforeEach
    void resetMessageSource() {
        I18nMessageUtil.setMessageSource(null);
    }

    @Test
    @DisplayName("throwException 的九种重载都抛 BizException，并保留错误码/消息/原因")
    void throwExceptionOverloads() {
        assertThatThrownBy(() -> SwakExceptionUtil.throwException("msg"))
                .isInstanceOf(BizException.class)
                .hasMessage("msg");

        RuntimeException cause = new RuntimeException("root");
        assertThatThrownBy(() -> SwakExceptionUtil.throwException(cause))
                .isInstanceOf(BizException.class)
                .hasCause(cause);

        assertThatThrownBy(() -> SwakExceptionUtil.throwException("msg", cause))
                .isInstanceOf(BizException.class)
                .hasMessage("msg")
                .hasCause(cause);

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND))
                .isInstanceOf(BizException.class)
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg())
                .satisfies(e -> assertThat(((BizException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND, "arg"))
                .isInstanceOf(BizException.class)
                .satisfies(e -> assertThat(((BizException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND, "自定义", "arg"))
                .isInstanceOf(BizException.class)
                .hasMessage("自定义");

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND, cause))
                .isInstanceOf(BizException.class)
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg())
                .hasCause(cause);

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND, "short"))
                .isInstanceOf(BizException.class)
                .hasMessage("short");

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(BasicErrCode.NOT_FOUND, "short", cause))
                .isInstanceOf(BizException.class)
                .hasMessage("short")
                .hasCause(cause);

        assertThatThrownBy(() -> SwakExceptionUtil.throwException(500, "integer code"))
                .isInstanceOf(BizException.class)
                .hasMessage("integer code")
                .satisfies(e -> assertThat(((BizException) e).getErrCode()).isEqualTo(500));
    }

    @Test
    @DisplayName("getFirstStackTrace 取第一帧；无堆栈时退回 message")
    void firstStackTrace() {
        RuntimeException withStack = new RuntimeException("boom");

        assertThat(SwakExceptionUtil.getFirstStackTrace(withStack))
                .isEqualTo(withStack.getStackTrace()[0].toString());

        RuntimeException noStack = new RuntimeException("no stack");
        noStack.setStackTrace(new StackTraceElement[0]);
        assertThat(SwakExceptionUtil.getFirstStackTrace(noStack)).isEqualTo("no stack");

    }

    @Test
    @DisplayName("getExceptionStackTrace 拼接自身与所有 cause 的堆栈")
    void exceptionStackTrace() {
        RuntimeException root = new RuntimeException("root-cause");
        RuntimeException middle = new RuntimeException("middle", root);
        IllegalStateException top = new IllegalStateException("top", middle);

        String trace = SwakExceptionUtil.getExceptionStackTrace(top);

        assertThat(trace)
                .startsWith("java.lang.IllegalStateException: top")
                .contains("Caused by: java.lang.RuntimeException: middle")
                .contains("Caused by: java.lang.RuntimeException: root-cause")
                .contains(SwakExceptionUtilTest.class.getName());
    }

    @Test
    @DisplayName("getRootCase 沿 cause 链走到最底层")
    void rootCase() {
        RuntimeException root = new RuntimeException("root");
        RuntimeException middle = new RuntimeException("middle", root);

        assertThat(SwakExceptionUtil.getRootCase(new RuntimeException("top", middle))).isSameAs(root);
        assertThat(SwakExceptionUtil.getRootCase(new RuntimeException("alone"))).hasMessage("alone");
    }

    @Test
    @DisplayName("getCauseExceptionName 返回自身到根因的类名列表")
    void causeExceptionName() {
        RuntimeException root = new IllegalArgumentException("root");
        RuntimeException top = new RuntimeException("top", root);

        List<String> names = SwakExceptionUtil.getCauseExceptionName(top);

        assertThat(names).containsExactly(
                RuntimeException.class.getName(), IllegalArgumentException.class.getName());
        assertThat(SwakExceptionUtil.isContains(top, IllegalArgumentException.class.getName())).isTrue();
        assertThat(SwakExceptionUtil.isContains(top, "java.io.IOException")).isFalse();
        assertThat(SwakExceptionUtil.getCauseExceptionName(null)).isEmpty();
    }
}
