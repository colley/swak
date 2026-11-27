package com.swak.test.license.spi;

import com.swak.common.dto.Response;
import com.swak.common.enums.BasicErrCode;
import com.swak.license.api.License;
import com.swak.license.api.LicenseManagementException;
import com.swak.license.provider.V4License;
import com.swak.license.spi.config.LicenseManager;
import com.swak.license.spi.controller.licIdxController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 授权查询接口既服务于前端展示，也用于生成授权申请所需的机器指纹。
 */
class LicIdxControllerTest {

    private static licIdxController controller(LicenseManager manager) {
        licIdxController controller = new licIdxController();
        ReflectionTestUtils.setField(controller, "licenseManager", manager);
        return controller;
    }

    @Test
    @DisplayName("读取已安装证书成功")
    void licenseInfo() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        License license = new V4License();
        license.setSubject("swak");
        when(manager.load()).thenReturn(license);

        Response<License> response = controller(manager).getLicense();

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getData()).isSameAs(license);
    }

    @Test
    @DisplayName("读取证书失败时返回业务错误，不把异常抛给前端")
    void licenseInfoFailure() throws Exception {
        LicenseManager manager = mock(LicenseManager.class);
        when(manager.load()).thenThrow(new LicenseManagementException(new IllegalStateException("no license")));

        Response<License> response = controller(manager).getLicense();

        assertThat(response.getCode()).isEqualTo(BasicErrCode.SWAK_ERROR.getCode());
        assertThat(response.getMsg()).isEqualTo("获取授权证书信息失败");
    }

    @Test
    @DisplayName("未装配 LicenseManager 时同样降级为业务错误")
    void licenseInfoWithoutManager() {
        Response<License> response = controller(null).getLicense();

        assertThat(response.getCode()).isEqualTo(BasicErrCode.SWAK_ERROR.getCode());
    }

    @SuppressWarnings("unchecked")
    @Test
    @DisplayName("服务器指纹字段名与 LicenseCheckExtra 的读取一致")
    void serverInfos() {
        Response<?> response = controller(null).getServerInfos();

        assertThat(response.isSuccess()).isTrue();
        Map<String, List<String>> data = (Map<String, List<String>>) response.getData();
        // LicenseCheckExtra#getIpAddress / getMacAddress 读的是小驼峰，字段名必须对齐
        assertThat(data).containsKeys("macAddress", "ipAddress");
        assertThat(data.get("macAddress")).isNotNull();
        assertThat(data.get("ipAddress")).isNotNull();
    }
}
