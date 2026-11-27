package com.swak.test.license.spi;

import com.swak.license.api.License;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseVerifyContext;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 授权上下文是线程级的：拦截器装进去，请求结束必须清干净，否则线程池会串数据。
 */
class LicenseVerifyContextTest {

    @AfterEach
    void clear() {
        LicenseVerifyContext.remove();
    }

    private static V4License licenseWithExtra() {
        V4License license = new V4License();
        license.setSubject("swak");
        Map<String, Object> extra = new LinkedHashMap<>();
        extra.put("eqpAmount", 10);
        extra.put("ipAddress", java.util.Collections.singletonList("10.0.0.1"));
        license.setExtra(extra);
        return license;
    }

    @Test
    @DisplayName("未安装证书时上下文为空，且每次都是同一线程实例")
    void emptyContext() {
        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
        assertThat(LicenseVerifyContext.getLicenseCheckExtra()).isNull();
        assertThat(LicenseVerifyContext.getContext()).isSameAs(LicenseVerifyContext.getContext());
    }

    @Test
    @DisplayName("install 把证书与扩展信息写入线程上下文")
    void install() {
        License license = licenseWithExtra();
        LicenseVerifyContext.install(license);

        assertThat(LicenseVerifyContext.getLicenseContext()).isSameAs(license);
        assertThat(LicenseVerifyContext.getLicenseCheckExtra().getInteger("eqpAmount")).isEqualTo(10);
        assertThat(LicenseVerifyContext.getLicenseCheckExtra().getIpAddress()).containsExactly("10.0.0.1");
    }

    @Test
    @DisplayName("证书没有 extra 时扩展信息退化为空集合，而不是抛 NPE")
    void installWithoutExtra() {
        V4License license = new V4License();
        license.setSubject("swak");

        LicenseVerifyContext.install(license);

        assertThat(LicenseVerifyContext.getLicenseContext()).isSameAs(license);
        assertThat(LicenseVerifyContext.getLicenseCheckExtra()).isNotNull().isEmpty();
    }

    @Test
    @DisplayName("remove 后线程上下文回到初始状态")
    void remove() {
        LicenseVerifyContext.install(licenseWithExtra());
        LicenseVerifyContext.remove();

        assertThat(LicenseVerifyContext.getLicenseContext()).isNull();
        assertThat(LicenseVerifyContext.getLicenseCheckExtra()).isNull();
    }

    @Test
    @DisplayName("restoreContext 可以把外部保存的上下文换回当前线程")
    void restore() {
        LicenseVerifyContext saved = LicenseVerifyContext.getContext();
        saved.setLicense(licenseWithExtra());
        LicenseVerifyContext.restoreContext(saved);

        assertThat(LicenseVerifyContext.getContext()).isSameAs(saved);
        assertThat(LicenseVerifyContext.getLicenseContext().getSubject()).isEqualTo("swak");
    }

    @Test
    @DisplayName("扩展信息从任意 POJO 的 JSON 形态解析，未识别字段按字符串读取")
    void extraFromPojo() {
        V4License license = new V4License();
        Map<String, Object> pojo = new LinkedHashMap<>();
        pojo.put("eqpAmount", 5);
        pojo.put("flag", Boolean.TRUE);
        license.setExtra(pojo);

        LicenseVerifyContext.install(license);
        assertThat(LicenseVerifyContext.getLicenseCheckExtra().getString("flag")).isEqualTo("TRUE");
        assertThat(LicenseVerifyContext.getLicenseCheckExtra().getInteger("eqpAmount")).isEqualTo(5);
    }
}
