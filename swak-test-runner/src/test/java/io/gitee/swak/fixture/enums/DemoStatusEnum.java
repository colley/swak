package io.gitee.swak.fixture.enums;

import com.swak.common.enums.EnumType;

/**
 * 本地枚举字典的测试夹具。
 * <p>
 * 故意包含一个 name 为空、一个 hidden、不同 order 的常量，用来验证
 * {@code LocalDictionaryServiceImpl} 的过滤与排序，以及
 * {@code LocalTypeRepository} 的注册/查询。
 * <p>
 * 注意：常量不能带类体（匿名子类会被 {@code Reflections} 当成独立类型扫到，
 * 其 {@code getSimpleName()} 为空、{@code getEnumConstants()} 为 null）。
 */
public enum DemoStatusEnum implements EnumType {

    ENABLED("1", "启用", "sys", 2, false),
    DISABLED("0", "停用", "sys", 1, false),
    NO_NAME("8", "", "sys", 3, false),
    SECRET("9", "隐藏项", "sys", 4, true),
    ;

    private final String value;

    private final String name;

    private final String category;

    private final int order;

    private final boolean hidden;

    DemoStatusEnum(String value, String name, String category, int order, boolean hidden) {
        this.value = value;
        this.name = name;
        this.category = category;
        this.order = order;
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
    public String category() {
        return category;
    }

    @Override
    public int order() {
        return order;
    }

    @Override
    public boolean isHidden() {
        return hidden;
    }
}
