package io.gitee.swak.fixture.json;

import com.fasterxml.jackson.annotation.JsonTypeInfo;

import java.util.List;

/**
 * {@code JacksonUtils} 测试夹具。
 * <p>放在 {@code io.gitee.swak.fixture} 下，避免被 {@code SwakAutoConfiguration} 的
 * {@code @ComponentScan("com.swak")} 扫到。</p>
 */
public final class JsonFixtures {

    private JsonFixtures() {
    }

    /**
     * 普通序列化对象：name 有值、nick 为 null（用于验证 NON_NULL 策略）。
     */
    public static class User {
        private String name;
        private String nick;
        private int age;
        private List<String> tags;

        public User() {
        }

        public User(String name, int age) {
            this.name = name;
            this.age = age;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public String getNick() {
            return nick;
        }

        public void setNick(String nick) {
            this.nick = nick;
        }

        public int getAge() {
            return age;
        }

        public void setAge(int age) {
            this.age = age;
        }

        public List<String> getTags() {
            return tags;
        }

        public void setTags(List<String> tags) {
            this.tags = tags;
        }
    }

    /**
     * 带类型信息的多态基类，子类型只能通过 {@code registerSubtype} 注册。
     */
    @JsonTypeInfo(use = JsonTypeInfo.Id.NAME, property = "type")
    public abstract static class Animal {
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    public static class Dog extends Animal {
        private int barkLevel;

        public int getBarkLevel() {
            return barkLevel;
        }

        public void setBarkLevel(int barkLevel) {
            this.barkLevel = barkLevel;
        }
    }
}
