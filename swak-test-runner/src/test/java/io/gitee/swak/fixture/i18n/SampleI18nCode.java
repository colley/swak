package io.gitee.swak.fixture.i18n;

import com.swak.common.dto.base.I18nCode;

/**
 * i18n 生成器扫描用的样例枚举。
 */
public enum SampleI18nCode implements I18nCode {

    OK("ok-msg", ""),

    FAIL("fail-msg", "failAlias");

    private final String fallback;

    private final String alias;

    SampleI18nCode(String fallback, String alias) {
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
