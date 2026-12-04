package com.swak.test.common.validation;

import com.swak.common.validation.constraintvalidators.EnumConstraintValidator;
import com.swak.common.validation.constraints.EnumValid;
import io.gitee.swak.fixture.enums.DemoStatusEnum;
import io.gitee.swak.fixture.enums.NoValueEnum;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link EnumConstraintValidator} 覆盖：空值策略（{@code notEmpty}）、按 {@code getValue()}
 * 匹配枚举、枚举缺 {@code getValue()} 时判定不通过。
 * <p>校验器不使用 {@code ConstraintValidatorContext}，这里直接传 {@code null}。</p>
 */
@DisplayName("EnumConstraintValidator 枚举值校验")
class EnumConstraintValidatorTest {

    @EnumValid(value = DemoStatusEnum.class)
    private String allowEmpty;

    @EnumValid(value = DemoStatusEnum.class, notEmpty = true)
    private String denyEmpty;

    @EnumValid(value = NoValueEnum.class)
    private String noValue;

    private static EnumConstraintValidator validatorOf(String fieldName) throws NoSuchFieldException {
        Field field = EnumConstraintValidatorTest.class.getDeclaredField(fieldName);
        EnumConstraintValidator validator = new EnumConstraintValidator();
        validator.initialize(field.getAnnotation(EnumValid.class));
        return validator;
    }

    @Test
    @DisplayName("notEmpty=false 时 null / 空串直接放行")
    void emptyAllowed() throws Exception {
        EnumConstraintValidator validator = validatorOf("allowEmpty");

        assertThat(validator.isValid(null, null)).isTrue();
        assertThat(validator.isValid("", null)).isTrue();
    }

    @Test
    @DisplayName("notEmpty=true 时 null / 空串判定不通过")
    void emptyDenied() throws Exception {
        EnumConstraintValidator validator = validatorOf("denyEmpty");

        assertThat(validator.isValid(null, null)).isFalse();
        assertThat(validator.isValid("", null)).isFalse();
    }

    @Test
    @DisplayName("按枚举 getValue() 匹配：命中为 true，未命中为 false")
    void matchValue() throws Exception {
        EnumConstraintValidator validator = validatorOf("allowEmpty");

        assertThat(validator.isValid("1", null)).isTrue();
        assertThat(validator.isValid("0", null)).isTrue();
        assertThat(validator.isValid("9", null)).isTrue();
        assertThat(validator.isValid("X", null)).isFalse();
        assertThat(validator.isValid("ENABLED", null)).isFalse();
    }

    @Test
    @DisplayName("枚举没有 getValue() 时记日志并返回 false，不抛异常")
    void enumWithoutGetValue() throws Exception {
        EnumConstraintValidator validator = validatorOf("noValue");

        assertThat(validator.isValid("A", null)).isFalse();
    }
}
