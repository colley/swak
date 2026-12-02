package com.swak.test.autoconfigure;

import com.swak.autoconfigure.runner.AppCommandLineRunner;
import com.swak.autoconfigure.runner.LocalEnumTypeInitializedAware;
import com.swak.autoconfigure.runner.ValidatorInitializedAware;
import com.swak.common.enums.LocalTypeRepository;
import com.swak.common.validation.ValidatorUtils;
import com.swak.core.aware.DelegatingAwareProcessorComposite;
import com.swak.core.environment.SystemEnvironmentConfigurable;
import io.gitee.swak.fixture.enums.DemoStatusEnum;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * 启动后置动作：校验器落地、本地枚举字典扫描注册、Aware 处理器统一触发。
 */
class StarterRunnerTest {

    @Test
    @DisplayName("没有 SystemEnvironmentConfigurable 时直接告警返回")
    void localEnumWithoutConfigurable() {
        LocalEnumTypeInitializedAware aware = new LocalEnumTypeInitializedAware();

        assertThatCode(aware::afterInstantiated).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("关闭初始化开关或没给 basePackage 时不扫描")
    void localEnumDisabled() {
        LocalEnumTypeInitializedAware aware = new LocalEnumTypeInitializedAware();
        ReflectionTestUtils.setField(aware, "systemEnvironmentConfigurable",
                new SystemEnvironmentConfigurable("io.gitee.swak.fixture.enums", false));

        aware.afterInstantiated();

        LocalEnumTypeInitializedAware noPackage = new LocalEnumTypeInitializedAware();
        ReflectionTestUtils.setField(noPackage, "systemEnvironmentConfigurable",
                new SystemEnvironmentConfigurable(true));

        assertThatCode(noPackage::afterInstantiated).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("开启后扫描 basePackage 下的 EnumType 并注册进仓库")
    void localEnumScanAndRegister() {
        LocalEnumTypeInitializedAware aware = new LocalEnumTypeInitializedAware();
        ReflectionTestUtils.setField(aware, "systemEnvironmentConfigurable",
                new SystemEnvironmentConfigurable(true, "io.gitee.swak.fixture.enums"));

        aware.afterInstantiated();

        assertThat(LocalTypeRepository.findLocalEnumTypeCode(DemoStatusEnum.class.getSimpleName()))
                .extracting(item -> item.getValue())
                .contains("1");
    }

    @Test
    @DisplayName("校验器为空时告警，不覆盖已有校验器")
    void validatorWithoutBean() {
        ValidatorInitializedAware aware = new ValidatorInitializedAware();

        assertThatCode(aware::afterInstantiated).doesNotThrowAnyException();
    }

    @Test
    @DisplayName("校验器存在时写入 ValidatorUtils 静态入口")
    void validatorRegistered() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        ValidatorInitializedAware aware = new ValidatorInitializedAware();
        ReflectionTestUtils.setField(aware, "validator", validator);

        aware.afterInstantiated();

        assertThat(ValidatorUtils.getValidator()).isSameAs(validator);
    }

    @Test
    @DisplayName("CommandLineRunner 触发一次 Aware 处理器")
    void commandLineRunnerTriggersAware() throws Exception {
        DelegatingAwareProcessorComposite composite = mock(DelegatingAwareProcessorComposite.class);
        AppCommandLineRunner runner = new AppCommandLineRunner();
        ReflectionTestUtils.setField(runner, "delegatingAwareProcessorComposite", composite);

        runner.run();

        verify(composite).afterInstantiated();
    }
}
