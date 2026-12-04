package io.gitee.swak.fixture.enums;

import com.swak.common.enums.EnumType;

/**
 * 枚举分类字典的测试夹具：值用于匹配 {@code DemoStatusEnum#category()}。
 * <p>
 * 常量不能带类体（匿名子类会被扫描器当成独立类型，{@code getEnumConstants()} 为 null）。
 */
public enum DemoCategoryEnum implements EnumType {

    SYS("sys", "系统", false),
    BIZ("biz", "业务", false),
    HIDDEN("hid", "隐藏分类", true),
    ;

    private final String value;

    private final String name;

    private final boolean hidden;

    DemoCategoryEnum(String value, String name, boolean hidden) {
        this.value = value;
        this.name = name;
        this.hidden = hidden;
    }

    @Override
    public String getValue() {
        return value;
    }

    @Override
    public String getName() {
        return name;
    }

    @Override
    public boolean isHidden() {
        return hidden;
    }
}
