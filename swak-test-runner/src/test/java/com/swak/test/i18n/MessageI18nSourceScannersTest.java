package com.swak.test.i18n;

import com.swak.common.dto.base.I18nCode;
import com.swak.i18n.generate.MessageI18nSourceScanners;
import io.gitee.swak.fixture.i18n.OtherI18nCode;
import io.gitee.swak.fixture.i18n.SampleI18nCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.IOException;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * i18n 属性文件生成器。
 */
@DisplayName("MessageI18nSourceScanners")
class MessageI18nSourceScannersTest {

    private static final String PACKAGE = "io.gitee.swak.fixture.i18n";

    private static final String SAMPLE = SampleI18nCode.class.getName();

    private static final String OTHER = OtherI18nCode.class.getName();

    @Test
    @DisplayName("扫描包内全部 I18nCode 枚举，输出 fallback 与 alias")
    void scansAllEnums() throws IOException {
        String content = MessageI18nSourceScanners.i18nScanner(new String[]{PACKAGE}, I18nCode.class);

        assertThat(content).contains(SAMPLE + ".OK=ok-msg");
        assertThat(content).contains(SAMPLE + ".FAIL=fail-msg");
        assertThat(content).contains(SAMPLE + ".FAIL.Alias=failAlias");
        assertThat(content).contains(OTHER + ".DONE=done-msg");
        // 没有别名的常量不写 Alias 行
        assertThat(content).doesNotContain(SAMPLE + ".OK.Alias").doesNotContain(OTHER + ".DONE.Alias");
        // 每个枚举前都有以类名作为注释的分节
        assertThat(content).contains("#" + SAMPLE).contains("#" + OTHER);
    }

    @Test
    @DisplayName("按枚举过滤后只输出命中的那一个")
    void filtersByEnum() throws IOException {
        String content = MessageI18nSourceScanners.i18nScanner(new String[]{PACKAGE}, I18nCode.class,
                SampleI18nCode.class);

        assertThat(content).contains(SAMPLE + ".OK=ok-msg").doesNotContain(OTHER);
    }

    @Test
    @DisplayName("过滤条件全部不命中时输出为空")
    void filtersNothing() throws IOException {
        String content = MessageI18nSourceScanners.i18nScanner(new String[]{PACKAGE}, I18nCode.class,
                SampleI18nCode.class, OtherI18nCode.class);
        assertThat(content).contains(SAMPLE).contains(OTHER);

        assertThat(MessageI18nSourceScanners.i18nScanner(new String[]{"io.gitee.swak.fixture.i18n.empty"},
                I18nCode.class)).isEmpty();
    }
}
