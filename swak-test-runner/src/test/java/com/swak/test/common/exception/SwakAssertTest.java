package com.swak.test.common.exception;

import com.swak.common.enums.BasicErrCode;
import com.swak.common.exception.ArgumentException;
import com.swak.common.exception.SwakAssert;
import com.swak.common.i18n.I18nMessageUtil;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collection;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SwakAssert} 覆盖：每个断言重载的兜底错误码与消息。
 * <p>关闭 {@code I18nMessageUtil} 的 messageSource，让「默认消息」分支可断言，
 * 否则结果取决于哪个测试上下文先加载。</p>
 */
@DisplayName("SwakAssert 断言与错误码")
class SwakAssertTest {

    @BeforeEach
    void resetMessageSource() {
        I18nMessageUtil.setMessageSource(null);
    }

    // ---------------------------------------------------------------- state

    @Test
    @DisplayName("state(expression)：为 true 不抛，为 false 抛 ArgumentException（1000 + 默认消息）")
    void stateDefault() {
        assertThatCode(() -> SwakAssert.state(true)).doesNotThrowAnyException();

        assertThatThrownBy(() -> SwakAssert.state(false))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("this expression must be true")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.PARAM_INVALID.getCode()));
    }

    @Test
    @DisplayName("state(expression, code, message)：message 作为兜底消息")
    void stateWithCodeAndMessage() {
        assertThatThrownBy(() -> SwakAssert.state(false, "E_001", "自定义消息"))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("自定义消息");
    }

    @Test
    @DisplayName("state(expression, message)：直接使用消息")
    void stateWithMessage() {
        assertThatThrownBy(() -> SwakAssert.state(false, "just message"))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("just message");
    }

    @Test
    @DisplayName("state(expression, Supplier)：错误码固定 BAD_REQUEST，消息惰性求值")
    void stateWithSupplier() {
        assertThatThrownBy(() -> SwakAssert.state(false, () -> "supplied"))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("supplied")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.BAD_REQUEST.getCode()));
    }

    @Test
    @DisplayName("state(expression, message, errorCode)：错误码取自入参")
    void stateWithErrorCode() {
        assertThatThrownBy(() -> SwakAssert.state(false, "not found", BasicErrCode.NOT_FOUND))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("not found")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));
    }

    @Test
    @DisplayName("state(expression, errorCode, args)：消息取错误码默认文案")
    void stateWithErrorCodeArgs() {
        assertThatThrownBy(() -> SwakAssert.state(false, BasicErrCode.NOT_FOUND, "id"))
                .isInstanceOf(ArgumentException.class)
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg())
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));
    }

    // --------------------------------------------------------------- notNull

    @Test
    @DisplayName("notNull：五个重载在非 null 时都不抛")
    void notNullPass() {
        assertThatCode(() -> {
            SwakAssert.notNull("v", "msg", BasicErrCode.NOT_FOUND);
            SwakAssert.notNull("v", "msg");
            SwakAssert.notNull("v", BasicErrCode.NOT_FOUND);
            SwakAssert.notNull("v", () -> "msg");
            SwakAssert.notNull("v");
        }).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("notNull：五个重载在 null 时各自抛对应错误码")
    void notNullFail() {
        assertThatThrownBy(() -> SwakAssert.notNull(null, "with code", BasicErrCode.NOT_FOUND))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("with code")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));

        assertThatThrownBy(() -> SwakAssert.notNull(null, "plain msg"))
                .hasMessage("plain msg")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.PARAM_MISS.getCode()));

        assertThatThrownBy(() -> SwakAssert.notNull(null, BasicErrCode.NOT_FOUND))
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg());

        assertThatThrownBy(() -> SwakAssert.notNull(null, () -> "supplied msg"))
                .hasMessage("supplied msg");

        assertThatThrownBy(() -> SwakAssert.notNull(null))
                .hasMessage(BasicErrCode.PARAM_MISS.getMsg());
    }

    @Test
    @DisplayName("notHasNull：任一元素为 null 即抛")
    void notHasNull() {
        assertThatCode(() -> SwakAssert.notHasNull("msg", "a", 1)).doesNotThrowAnyException();

        assertThatThrownBy(() -> SwakAssert.notHasNull("缺少参数", "a", null))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("缺少参数")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.PARAM_MISS.getCode()));
    }

    // -------------------------------------------------------------- notEmpty

    @Test
    @DisplayName("notEmpty(Collection)：三个重载")
    void notEmptyCollection() {
        assertThatCode(() -> {
            SwakAssert.notEmpty(List.of(1));
            SwakAssert.notEmpty(List.of(1), "msg");
            SwakAssert.notEmpty(List.of(1), BasicErrCode.NOT_FOUND);
            SwakAssert.notEmpty(List.of(1), "msg", BasicErrCode.NOT_FOUND, "arg");
        }).doesNotThrowAnyException();

        assertThatThrownBy(() -> SwakAssert.notEmpty((Collection<?>) List.of()))
                .isInstanceOf(ArgumentException.class)
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.PARAM_MISS.getCode()));

        assertThatThrownBy(() -> SwakAssert.notEmpty(List.of(), "collection empty"))
                .hasMessage("collection empty");

        assertThatThrownBy(() -> SwakAssert.notEmpty(List.of(), BasicErrCode.NOT_FOUND))
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg())
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));

        assertThatThrownBy(() -> SwakAssert.notEmpty(List.of(), "still msg",
                BasicErrCode.NOT_FOUND, "arg"))
                .hasMessage("still msg")
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));
    }

    @Test
    @DisplayName("notEmpty(Collection)：null 也算空")
    void notEmptyNullCollection() {
        assertThatThrownBy(() -> SwakAssert.notEmpty((Collection<?>) null))
                .isInstanceOf(ArgumentException.class);
    }

    @Test
    @DisplayName("notEmpty(Map)：四个重载")
    void notEmptyMap() {
        assertThatCode(() -> {
            SwakAssert.notEmpty(Map.of("k", "v"));
            SwakAssert.notEmpty(Map.of("k", "v"), "msg");
            SwakAssert.notEmpty(Map.of("k", "v"), BasicErrCode.NOT_FOUND);
            SwakAssert.notEmpty(Map.of("k", "v"), "msg", BasicErrCode.NOT_FOUND, "arg");
        }).doesNotThrowAnyException();

        assertThatThrownBy(() -> SwakAssert.notEmpty(Map.of()))
                .hasMessage("this map must not be empty");

        assertThatThrownBy(() -> SwakAssert.notEmpty(Map.of(), "map empty"))
                .hasMessage("map empty");

        assertThatThrownBy(() -> SwakAssert.notEmpty(Map.of(), BasicErrCode.NOT_FOUND))
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg());

        assertThatThrownBy(() -> SwakAssert.notEmpty(Map.of(), "map msg",
                BasicErrCode.NOT_FOUND, "arg"))
                .hasMessage("map msg");

        assertThatThrownBy(() -> SwakAssert.notEmpty((Map<?, ?>) null))
                .isInstanceOf(ArgumentException.class);
    }

    // -------------------------------------------------------------- notBlank

    @Test
    @DisplayName("notBlank：三个重载，空白串与 null 都算空")
    void notBlank() {
        assertThatCode(() -> {
            SwakAssert.notBlank("v", "msg");
            SwakAssert.notBlank("v", BasicErrCode.NOT_FOUND);
            SwakAssert.notBlank("v", "msg", BasicErrCode.NOT_FOUND, "arg");
        }).doesNotThrowAnyException();

        assertThatThrownBy(() -> SwakAssert.notBlank("  ", "blank msg"))
                .isInstanceOf(ArgumentException.class)
                .hasMessage("blank msg");

        assertThatThrownBy(() -> SwakAssert.notBlank(null, BasicErrCode.NOT_FOUND))
                .hasMessage(BasicErrCode.NOT_FOUND.getMsg())
                .satisfies(e -> assertThat(((ArgumentException) e).getErrCode())
                        .isEqualTo(BasicErrCode.NOT_FOUND.getCode()));

        assertThatThrownBy(() -> SwakAssert.notBlank("", "依然 msg", BasicErrCode.NOT_FOUND, "arg"))
                .hasMessage("依然 msg");
    }
}
