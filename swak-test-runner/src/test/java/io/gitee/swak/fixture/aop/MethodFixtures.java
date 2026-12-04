package io.gitee.swak.fixture.aop;

import java.util.Comparator;

/**
 * {@code MethodProvider} 测试夹具：泛型实现类会生成桥方法，用于验证桥方法还原。
 */
public final class MethodFixtures {

    private MethodFixtures() {
    }

    /** 单参数桥方法：compareTo(Object) → compareTo(Person) */
    public static class Person implements Comparable<Person> {
        private final String name;

        public Person(String name) {
            this.name = name;
        }

        public String getName() {
            return name;
        }

        @Override
        public int compareTo(Person other) {
            return name.compareTo(other.name);
        }
    }

    /** 双参数桥方法：compare(Object,Object) → compare(Person,Person)，覆盖参数描述解析 */
    public static class PersonComparator implements Comparator<Person> {
        @Override
        public int compare(Person left, Person right) {
            return left.getName().compareTo(right.getName());
        }
    }
}
