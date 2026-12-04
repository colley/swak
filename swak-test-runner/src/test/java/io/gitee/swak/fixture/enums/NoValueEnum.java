package io.gitee.swak.fixture.enums;

/**
 * 没有 {@code getValue()} 的枚举：用于验证 {@code EnumConstraintValidator} 取不到方法时
 * 记日志并判定为不通过，而不是抛异常。
 */
public enum NoValueEnum {
    A, B;
}
