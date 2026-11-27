package com.swak.test.i18n;

import com.swak.common.exception.ArgumentException;
import com.swak.i18n.aggregate.AggregateResourceBundleMessageSource;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.NoSuchMessageException;

import java.util.Locale;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 聚合消息源：直接读 classpath 上真实的 {@code i18n/ResultMessages*.properties}。
 */
@DisplayName("AggregateResourceBundleMessageSource")
class AggregateMessageSourceTest {

    private static final String SUCCESS_KEY = "com.swak.common.enums.BasicErrCode.SUCCESS";

    private static AggregateResourceBundleMessageSource aggregateSource() throws Exception {
        AggregateResourceBundleMessageSource source = new AggregateResourceBundleMessageSource(true);
        source.setBasenames("i18n/ResultMessages");
        source.afterPropertiesSet();
        return source;
    }

    @Test
    @DisplayName("按语言返回对应文案")
    void resolvesByLocale() throws Exception {
        AggregateResourceBundleMessageSource source = aggregateSource();
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.US)).isEqualTo("Success");
        // 无对应语言文件时回落默认文件（中文）
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.FRANCE)).isEqualTo("操作成功");
    }

    @Test
    @DisplayName("带参数的消息按 MessageFormat 渲染")
    void formatsArguments() throws Exception {
        AggregateResourceBundleMessageSource source = aggregateSource();
        String message = source.getMessage("com.swak.excel.enums.ExcelErrCode.BIZ_ROW_ERROR",
                new Object[]{"sheet1", 3, "abc"}, Locale.SIMPLIFIED_CHINESE);
        assertThat(message).isEqualTo("[sheet1] 第3行数据“abc”不合法");
    }

    @Test
    @DisplayName("未知 key：默认抛异常，开启 useCodeAsDefaultMessage 后返回 key")
    void unknownKey() throws Exception {
        AggregateResourceBundleMessageSource source = aggregateSource();
        assertThatThrownBy(() -> source.getMessage("no.such.key", null, Locale.US))
                .isInstanceOf(NoSuchMessageException.class);

        source.setUseCodeAsDefaultMessage(true);
        assertThat(source.getMessage("no.such.key", null, Locale.US)).isEqualTo("no.such.key");
    }

    @Test
    @DisplayName("bundle 不存在时返回 null，最终按未知 key 处理")
    void missingBundle() throws Exception {
        AggregateResourceBundleMessageSource source = new AggregateResourceBundleMessageSource(true);
        source.setBasenames("i18n/NoSuchMessages");
        source.afterPropertiesSet();

        assertThat(source.doGetBundle(Locale.US)).isNull();
        assertThatThrownBy(() -> source.getMessage(SUCCESS_KEY, null, Locale.US))
                .isInstanceOf(NoSuchMessageException.class);
    }

    @Test
    @DisplayName("cacheMillis=0 时不走缓存，每次都重新加载")
    void uncachedMode() throws Exception {
        AggregateResourceBundleMessageSource source = aggregateSource();
        source.setCacheMillis(0);
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
    }

    @Test
    @DisplayName("默认缓存模式下第二次命中缓存")
    void cachedMode() throws Exception {
        AggregateResourceBundleMessageSource source = aggregateSource();
        assertThat(source.doGetBundle(Locale.SIMPLIFIED_CHINESE)).isNotNull();
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.SIMPLIFIED_CHINESE)).isEqualTo("操作成功");
    }

    @Test
    @DisplayName("构造器：basenames 为空直接报错")
    void requiresBasenames() throws Exception {
        assertThatThrownBy(() -> new AggregateResourceBundleMessageSource(new String[0]))
                .isInstanceOf(ArgumentException.class);
    }

    @Test
    @DisplayName("构造器直接指定 basenames 也能解析")
    void constructorBasenames() throws Exception {
        AggregateResourceBundleMessageSource source =
                new AggregateResourceBundleMessageSource(new String[]{"i18n/ResultMessages"});
        source.afterPropertiesSet();
        assertThat(source.getMessage(SUCCESS_KEY, null, Locale.US)).isEqualTo("Success");
    }
}
