package com.swak.test.core;

import com.swak.core.support.SpringBeanFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.support.GenericApplicationContext;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link SpringBeanFactory} 持有的是静态上下文引用，用例结束后要还原，避免污染其它用例。
 */
class SpringBeanFactoryTest {

    private Field contextField;

    private Object previous;

    @BeforeEach
    void captureContext() throws Exception {
        Class<?> holder = Class.forName("com.swak.core.support.SpringBeanFactory$ApplicationContextUtil");
        contextField = holder.getDeclaredField("applicationContext");
        contextField.setAccessible(true);
        previous = contextField.get(null);
    }

    @AfterEach
    void restoreContext() throws Exception {
        contextField.set(null, previous);
    }

    @Test
    @DisplayName("未设置上下文时 hasSpringContext 为 false，getContext 抛 IllegalStateException")
    void noContext() throws Exception {
        contextField.set(null, null);

        assertThat(SpringBeanFactory.hasSpringContext()).isFalse();
        assertThatThrownBy(SpringBeanFactory::getContext)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("not yet init");
    }

    @Test
    @DisplayName("上下文关闭后 hasSpringContext 视为没有上下文，SPI 才能回落到其它实现")
    void closedContextIsNotUsable() throws Exception {
        GenericApplicationContext context = new GenericApplicationContext();
        context.refresh();
        contextField.set(null, context);

        assertThat(SpringBeanFactory.hasSpringContext()).isTrue();
        assertThat(SpringBeanFactory.getContext()).isSameAs(context);

        context.close();
        assertThat(SpringBeanFactory.hasSpringContext()).isFalse();
    }
}
