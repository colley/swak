package com.swak.test.license.spi;

import com.swak.license.api.License;
import com.swak.license.api.LicenseValidationException;
import com.swak.license.core.spi.DefaultMessage;
import com.swak.license.provider.V4License;
import com.swak.license.spi.event.LicensePrinter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.i18n.LocaleContextHolder;

import javax.security.auth.x500.X500Principal;
import java.util.Calendar;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 启动横幅是授权数据唯一对人可见的出口，字段缺失/类型异常都不能让启动挂掉。
 */
class LicensePrinterTest {

    private static License license() {
        V4License license = new V4License();
        license.setSubject("swak");
        license.setIssuer(new X500Principal("CN=swak,OU=dev"));
        license.setHolder(new X500Principal("CN=swak"));
        license.setNotBefore(date(2026, Calendar.JANUARY, 1));
        license.setNotAfter(date(2027, Calendar.JANUARY, 1));

        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("eqpAmount", 20);
        extra.put("gatherAmount", -1);
        extra.put("processTypeAmount", "-1");
        extra.put("expired", false);
        license.setExtra(extra);
        return license;
    }

    private static Date date(int year, int month, int day) {
        Calendar calendar = Calendar.getInstance();
        calendar.clear();
        calendar.set(year, month, day);
        return calendar.getTime();
    }

    @Test
    @DisplayName("成功横幅包含证书主体、有效期与扩展信息，-1 展示为 Unlimited")
    void banner() {
        String banner = LicensePrinter.buildLicenseBanner(license());

        assertThat(banner)
                .contains("License授权证书安装成功")
                .contains(":: 证书名称")
                .contains("swak")
                .contains(":: Issuer")
                .contains(":: Holder")
                .contains("2026-01-01")
                .contains("2027-01-01")
                .contains(":: 本服务器IP")
                .contains(":: 本服务器MAC")
                .contains(":: eqpAmount")
                .contains("Unlimited")
                .contains("processTypeAmount")
                .contains("20");
    }

    @Test
    @DisplayName("字段全空时用 Unknown 占位，不抛异常")
    void bannerWithNullFields() {
        String banner = LicensePrinter.buildLicenseBanner(new V4License());
        assertThat(banner).contains("Unknown").contains("License授权证书安装成功");
    }

    @Test
    @DisplayName("超长字段名不补空格，也不会截断")
    void bannerWithLongKey() {
        V4License license = (V4License) license();
        @SuppressWarnings("unchecked")
        Map<String, Object> extra = (Map<String, Object>) license.getExtra();
        String longKey = "processTypeAmountLimitTotalAmount";
        extra.put(longKey, 1);

        String banner = LicensePrinter.buildLicenseBanner(license);
        assertThat(banner).contains(":: " + longKey + " :: 1");
    }

    @Test
    @DisplayName("失败横幅：带证书时打印证书信息与失败原因")
    void errorBanner() {
        LocaleContextHolder.setLocale(Locale.SIMPLIFIED_CHINESE);
        License license = license();
        LicenseValidationException exception =
                new LicenseValidationException(new DefaultMessage("证书已过期"), license);

        String banner = LicensePrinter.buildLicenseError(exception);
        assertThat(banner)
                .contains("License授权证书验证失败")
                .contains("证书已过期")
                .contains(":: 证书名称")
                .contains(":: eqpAmount")
                .contains("Unlimited");
    }

    @Test
    @DisplayName("失败横幅：证书为空时只打印原因")
    void errorBannerWithoutLicense() {
        LicenseValidationException exception =
                new LicenseValidationException(new DefaultMessage("没有已安装的证书"));

        String banner = LicensePrinter.buildLicenseError(exception);
        assertThat(banner)
                .contains("License授权证书验证失败")
                .contains("没有已安装的证书")
                .doesNotContain(":: 证书名称");
    }

    @Test
    @DisplayName("渲染过程出错时返回空串，把异常吞在打印层")
    void bannerSwallowsFailure() {
        V4License broken = new V4License() {
            @Override
            public Object getExtra() {
                throw new IllegalStateException("boom");
            }
        };
        assertThat(LicensePrinter.buildLicenseBanner(broken)).isEmpty();
        assertThat(LicensePrinter.buildLicenseError(
                new LicenseValidationException(new DefaultMessage("x"), broken))).isEmpty();
    }
}
