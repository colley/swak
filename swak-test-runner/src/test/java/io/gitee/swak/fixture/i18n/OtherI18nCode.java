package io.gitee.swak.fixture.i18n;

import com.swak.common.dto.base.I18nCode;

/**
 * 第二个样例枚举，用于验证扫描器的过滤能力。
 */
public enum OtherI18nCode implements I18nCode {

    DONE("done-msg", "");

    private final String fallback;

    private final String alias;

    OtherI18nCode(String fallback, String alias) {
        this.fallback = fallback;
        this.alias = alias;
    }

    @Override
    public String fallback() {
        return fallback;
    }

    @Override
    public String getAlias() {
        return alias;
    }
}
