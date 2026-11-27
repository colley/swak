package com.swak.test.i18n;

import com.swak.common.exception.ArgumentException;
import com.swak.i18n.aggregate.AggregateBundle;
import com.swak.i18n.aggregate.AggregateResourceBundleLocator;
import com.swak.i18n.aggregate.DelegatingResourceBundleLocator;
import com.swak.i18n.aggregate.PlatformResourceBundleLocator;
import com.swak.i18n.aggregate.ResourceBundleLocator;
import com.swak.i18n.util.GetClassLoader;
import com.swak.i18n.util.GetMethod;
import com.swak.i18n.util.IteratorEnumeration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Enumeration;
import java.util.List;
import java.util.ListResourceBundle;
import java.util.Locale;
import java.util.ResourceBundle;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 资源定位器与聚合 bundle。
 */
@DisplayName("ResourceBundle 定位器与工具类")
class ResourceBundleLocatorTest {

    private static final String BUNDLE = "i18n/ResultMessages";

    private static final String SUCCESS_KEY = "com.swak.common.enums.BasicErrCode.SUCCESS";

    // ------------------------------------------------------- Platform 定位器

    @Test
    @DisplayName("Platform：默认、指定 classloader、聚合三种构造都能加载")
    void platformLocator() {
        assertThat(new PlatformResourceBundleLocator(BUNDLE).getResourceBundle(Locale.SIMPLIFIED_CHINESE)
                .getString(SUCCESS_KEY)).isEqualTo("操作成功");

        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        assertThat(new PlatformResourceBundleLocator(BUNDLE, contextLoader)
                .getResourceBundle(Locale.US).getString(SUCCESS_KEY)).isEqualTo("Success");

        // aggregate=true 走 AggregateResourceBundleControl
        assertThat(new PlatformResourceBundleLocator(BUNDLE, null, true)
                .getResourceBundle(Locale.US).getString(SUCCESS_KEY)).isEqualTo("Success");
    }

    @Test
    @DisplayName("Platform：用户 classloader 找不到时逐级回落，最终找不到返回 null")
    void platformLocatorFallback() {
        ClassLoader empty = new URLClassLoader(new java.net.URL[0], null);
        // 用户 loader 找不到 → context 找到了
        assertThat(new PlatformResourceBundleLocator(BUNDLE, empty)
                .getResourceBundle(Locale.US)).isNotNull();

        ClassLoader original = Thread.currentThread().getContextClassLoader();
        Thread.currentThread().setContextClassLoader(empty);
        try {
            // 用户 loader 与 context 都找不到 → 用定位器自身所在 classloader
            assertThat(new PlatformResourceBundleLocator(BUNDLE).getResourceBundle(Locale.US)).isNotNull();
            assertThat(new PlatformResourceBundleLocator("i18n/NoSuchMessages").getResourceBundle(Locale.US)).isNull();
        } finally {
            Thread.currentThread().setContextClassLoader(original);
        }
    }

    @Test
    @DisplayName("Platform：bundleName 为空直接报错")
    void platformRequiresBundleName() {
        assertThatThrownBy(() -> new PlatformResourceBundleLocator(" ", null))
                .isInstanceOf(ArgumentException.class);
    }

    // ------------------------------------------------------- 聚合定位器

    @Test
    @DisplayName("Aggregate：合并多个 bundle，delegate 结果参与合并")
    void aggregateLocator() {
        AggregateResourceBundleLocator locator =
                new AggregateResourceBundleLocator(Collections.singletonList(BUNDLE));
        ResourceBundle bundle = locator.getResourceBundle(Locale.US);
        assertThat(bundle.getString(SUCCESS_KEY)).isEqualTo("Success");

        ResourceBundleLocator delegate = locale -> new ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][]{{"extra.key", "extra"}};
            }
        };
        AggregateResourceBundleLocator withDelegate =
                new AggregateResourceBundleLocator(Collections.singletonList(BUNDLE), delegate);
        ResourceBundle merged = withDelegate.getResourceBundle(Locale.US);
        assertThat(merged.getString(SUCCESS_KEY)).isEqualTo("Success");
        assertThat(merged.getString("extra.key")).isEqualTo("extra");
    }

    @Test
    @DisplayName("Aggregate：全部缺失时返回 null，空列表直接报错")
    void aggregateLocatorEmpty() {
        AggregateResourceBundleLocator locator =
                new AggregateResourceBundleLocator(Collections.singletonList("i18n/NoSuchMessages"));
        assertThat(locator.getResourceBundle(Locale.US)).isNull();

        assertThatThrownBy(() -> new AggregateResourceBundleLocator(new ArrayList<>()))
                .isInstanceOf(ArgumentException.class);
    }

    @Test
    @DisplayName("Aggregate：三参构造开启聚合后仍能加载")
    void aggregateLocatorWithFlag() {
        AggregateResourceBundleLocator locator = new AggregateResourceBundleLocator(
                Collections.singletonList(BUNDLE), Thread.currentThread().getContextClassLoader(), true);
        assertThat(locator.getResourceBundle(Locale.SIMPLIFIED_CHINESE).getString(SUCCESS_KEY))
                .isEqualTo("操作成功");
    }

    // ------------------------------------------------------- Delegating

    @Test
    @DisplayName("Delegating：无 delegate 返回 null，有则透传")
    void delegatingLocator() {
        assertThat(new DelegatingResourceBundleLocator(null).getResourceBundle(Locale.US)).isNull();

        ResourceBundle bundle = new ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][]{{"k", "v"}};
            }
        };
        assertThat(new DelegatingResourceBundleLocator(locale -> bundle).getResourceBundle(Locale.US))
                .isSameAs(bundle);
    }

    // ------------------------------------------------------- AggregateBundle

    @Test
    @DisplayName("AggregateBundle：先出现的 key 生效，null 列表得到空 bundle")
    void aggregateBundle() {
        ResourceBundle first = new ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][]{{"dup", "first"}, {"a", "1"}};
            }
        };
        ResourceBundle second = new ListResourceBundle() {
            @Override
            protected Object[][] getContents() {
                return new Object[][]{{"dup", "second"}, {"b", "2"}};
            }
        };

        AggregateBundle bundle = new AggregateBundle(Arrays.asList(first, second));
        assertThat(bundle.getString("dup")).isEqualTo("first");
        assertThat(bundle.getString("b")).isEqualTo("2");
        assertThat(Collections.list(bundle.getKeys())).contains("a", "b", "dup");

        AggregateBundle empty = new AggregateBundle(null);
        assertThat(Collections.list(empty.getKeys())).isEmpty();
        assertThat(empty.containsKey("a")).isFalse();
    }

    // ------------------------------------------------------- 工具类

    @Test
    @DisplayName("GetClassLoader：上下文与指定类两种来源")
    void getClassLoader() {
        assertThat(GetClassLoader.fromContext().run())
                .isSameAs(Thread.currentThread().getContextClassLoader());
        assertThat(GetClassLoader.fromClass(ResourceBundleLocatorTest.class).run())
                .isSameAs(ResourceBundleLocatorTest.class.getClassLoader());
        assertThatThrownBy(() -> GetClassLoader.fromClass(null))
                .isInstanceOf(ArgumentException.class);
    }

    @Test
    @DisplayName("GetMethod：存在返回方法，不存在返回 null")
    void getMethod() {
        Method getModule = GetMethod.action(Class.class, "getModule").run();
        assertThat(getModule).isNotNull();
        assertThat(GetMethod.action(Class.class, "noSuchMethod").run()).isNull();
    }

    @Test
    @DisplayName("IteratorEnumeration：包装迭代器，null 报错")
    void iteratorEnumeration() {
        Enumeration<String> enumeration = new IteratorEnumeration<>(List.of("a", "b").iterator());
        List<String> values = new ArrayList<>();
        while (enumeration.hasMoreElements()) {
            values.add(enumeration.nextElement());
        }
        assertThat(values).containsExactly("a", "b");

        assertThatThrownBy(() -> new IteratorEnumeration<>(null))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("Source must not be null");
    }
}
