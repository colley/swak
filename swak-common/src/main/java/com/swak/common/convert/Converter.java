package com.swak.common.convert;

/**
 * @author colley.ma
 * @since 3.0.0
 */
public interface Converter<T> {

    T convert(Object value, T defaultValue, String... dataFormats);

    default T convert(Object value, T defaultValue) {
        // 必须显式传空数组：传 (String) null 会变成 {null}，让实现类误判为「指定了格式」，
        // 从而跳过无格式时的自动识别（如 DateConverter 的 13/19/23 位长度判断）
        return convert(value, defaultValue, new String[0]);
    }

    default T convert(Object value) {
        return convert(value, null);
    }

    String convertToStr(T value, String defaultValue, String... dataFormat);

    default String convertToStr(T value) {
        return convertToStr(value, null);
    }

    static String getGlobalDateFormat() {
        return FormatRegisterFactory.getDateFormat();
    }
}
