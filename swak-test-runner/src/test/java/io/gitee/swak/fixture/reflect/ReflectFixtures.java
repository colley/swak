package io.gitee.swak.fixture.reflect;

import java.util.List;
import java.util.Map;

/**
 * {@code ReflectionKit} 测试夹具：继承链、同名属性覆盖、静态/transient 属性、泛型父类。
 */
public final class ReflectFixtures {

    private ReflectFixtures() {
    }

    public static class Parent {
        private String inherited = "parent";
        private String overridden = "parent-version";
        private transient String parentTransient = "pt";
        public static String PARENT_STATIC = "ps";

        public String getInherited() {
            return inherited;
        }
    }

    public static class Child extends Parent {
        private String own = "child";
        /** 与父类同名，应覆盖父类声明 */
        private String overridden = "child-version";
        private transient String childTransient = "ct";
        public static String CHILD_STATIC = "cs";

        public String getOwn() {
            return own;
        }
    }

    public static class StringHolder extends GenericBase<String> {
    }

    public static class MapHolder extends GenericBase<Map<String, List<String>>> {
    }

    public static class GenericBase<T> {
    }

    public static class NoGenericBase extends Parent {
    }
}
