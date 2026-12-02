package io.gitee.swak.fixture.condition;

import com.swak.autoconfigure.condition.ConditionalExtOnProperty;
import com.swak.autoconfigure.condition.ConditionalSymbol;
import com.swak.autoconfigure.condition.EnvironmentConditional;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 装配条件测试用的配置类。
 * <p>
 * 必须放在 {@code com.swak} 之外：主 starter 的 {@code @ComponentScan("com.swak")} 会扫描测试类所在包，
 * 带条件的 {@code @Configuration} 会被当成真实配置加载（下面 {@link BrokenConfigs} 会直接把上下文打挂）。
 */
public final class ConditionFixtures {

    private ConditionFixtures() {
    }

    @Configuration
    public static class EnvConfig {

        @Bean
        @EnvironmentConditional(env = {"dev"})
        public String devOnly() {
            return "dev";
        }

        @Bean
        @EnvironmentConditional(env = {"dev"}, reversed = true)
        public String notDev() {
            return "not-dev";
        }

        @Bean
        @EnvironmentConditional
        public String anyEnv() {
            return "any";
        }
    }

    @Configuration
    public static class PropertyConfig {

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.eq", havingValue = "on")
        public String eqWithValue() {
            return "eq";
        }

        @Bean
        @ConditionalExtOnProperty(name = "on", prefix = "swak.test")
        public String eqWithoutValue() {
            return "eq-default";
        }

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.off", havingValue = "on", symbol = ConditionalSymbol.NE)
        public String neWithValue() {
            return "ne";
        }

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.ne", symbol = ConditionalSymbol.NE)
        public String neWithoutValue() {
            return "ne-default";
        }

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.blank", symbol = ConditionalSymbol.IS_EMPTY)
        public String isEmpty() {
            return "empty";
        }

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.text", symbol = ConditionalSymbol.IS_NOT_EMPTY)
        public String isNotEmpty() {
            return "not-empty";
        }

        @Bean
        @ConditionalExtOnProperty(name = "swak.test.absent", matchIfMissing = true)
        public String missingAllowed() {
            return "missing";
        }
    }

    /** 注解用法错误，启动即应失败。 */
    public static final class BrokenConfigs {

        private BrokenConfigs() {
        }

        @Configuration
        public static class NoNameConfig {
            @Bean
            @ConditionalExtOnProperty(havingValue = "x")
            public String broken() {
                return "broken";
            }
        }

        @Configuration
        public static class NameAndValueConfig {
            @Bean
            @ConditionalExtOnProperty(name = "a", value = "b")
            public String broken() {
                return "broken";
            }
        }
    }
}
