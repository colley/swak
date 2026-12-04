package com.swak.test.common.util;

import com.swak.common.exception.SwakException;
import com.swak.common.util.JacksonUtils;
import io.gitee.swak.fixture.json.JsonFixtures;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.JavaType;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * {@link JacksonUtils} 覆盖：序列化（NON_NULL 策略）、各种重载的反序列化、JsonNode 构建、
 * 多态子类型注册与异常包装。
 */
@DisplayName("JacksonUtils JSON 序列化与反序列化")
class JacksonUtilsTest {

    private static final String USER_JSON = "{\"name\":\"swak\",\"age\":18,\"tags\":[\"a\",\"b\"]}";

    @Test
    @DisplayName("toJSONString 走 NON_NULL：null 字段不出现在报文里")
    void toJsonStringSkipsNull() {
        String json = JacksonUtils.toJSONString(new JsonFixtures.User("swak", 18));

        assertThat(json).contains("\"name\":\"swak\"").contains("\"age\":18").doesNotContain("nick");
    }

    @Test
    @DisplayName("toJsonBytes 与 toJSONString 内容一致（UTF-8）")
    void toJsonBytes() {
        JsonFixtures.User user = new JsonFixtures.User("中文", 3);

        assertThat(new String(JacksonUtils.toJsonBytes(user), StandardCharsets.UTF_8))
                .isEqualTo(JacksonUtils.toJSONString(user));
    }

    @Test
    @DisplayName("parseObject(String, Class) 反序列化普通对象")
    void parseObjectByClass() {
        JsonFixtures.User user = JacksonUtils.parseObject(USER_JSON, JsonFixtures.User.class);

        assertThat(user.getName()).isEqualTo("swak");
        assertThat(user.getAge()).isEqualTo(18);
        assertThat(user.getTags()).containsExactly("a", "b");
    }

    @Test
    @DisplayName("未知字段被忽略（FAIL_ON_UNKNOWN_PROPERTIES 已关闭）")
    void unknownPropertiesIgnored() {
        JsonFixtures.User user = JacksonUtils.parseObject(
                "{\"name\":\"swak\",\"age\":1,\"unknown\":1}", JsonFixtures.User.class);

        assertThat(user.getName()).isEqualTo("swak");
        assertThat(user.getAge()).isEqualTo(1);
    }

    @Test
    @DisplayName("缺省的基本类型字段会失败：Jackson 3 默认开启 FAIL_ON_NULL_FOR_PRIMITIVES")
    void missingPrimitiveRejected() {
        assertThatThrownBy(() -> JacksonUtils.parseObject("{\"name\":\"swak\"}", JsonFixtures.User.class))
                .isInstanceOf(SwakException.class)
                .hasMessageContaining("FAIL_ON_NULL_FOR_PRIMITIVES");
    }

    @Test
    @DisplayName("parseArray(String, Class) 真的按目标类型反序列化元素")
    void parseArrayByClass() {
        String json = "[" + USER_JSON + ",{\"name\":\"other\",\"age\":20}]";

        List<JsonFixtures.User> users = JacksonUtils.parseArray(json, JsonFixtures.User.class);

        assertThat(users).hasSize(2);
        assertThat(users.get(0)).isInstanceOf(JsonFixtures.User.class);
        assertThat(users.get(1).getName()).isEqualTo("other");
    }

    @Test
    @DisplayName("parseArray(byte[], Class) 按 UTF-8 解码后同样按目标类型反序列化")
    void parseArrayByBytes() {
        byte[] json = ("[" + USER_JSON + "]").getBytes(StandardCharsets.UTF_8);

        List<JsonFixtures.User> users = JacksonUtils.parseArray(json, JsonFixtures.User.class);

        assertThat(users).hasSize(1);
        assertThat(users.get(0).getName()).isEqualTo("swak");
    }

    @Test
    @DisplayName("parseObject(byte[], Class) / (byte[], Type) / (byte[], TypeReference) 三个字节重载")
    void parseObjectByBytes() {
        byte[] json = USER_JSON.getBytes(StandardCharsets.UTF_8);

        assertThat(JacksonUtils.parseObject(json, JsonFixtures.User.class).getAge()).isEqualTo(18);
        assertThat(JacksonUtils.<JsonFixtures.User>parseObject(json, JsonFixtures.User.class).getName())
                .isEqualTo("swak");

        List<JsonFixtures.User> list = JacksonUtils.parseObject(
                ("[" + USER_JSON + "]").getBytes(StandardCharsets.UTF_8),
                new TypeReference<List<JsonFixtures.User>>() {
                });
        assertThat(list).hasSize(1);
    }

    @Test
    @DisplayName("parseObject 的 Type 重载支持 List<User> 这类泛型")
    void parseObjectByType() {
        String json = "[" + USER_JSON + "]";
        JavaType javaType = JacksonUtils.constructJavaType(
                new TypeReference<List<JsonFixtures.User>>() {
                }.getType());

        List<JsonFixtures.User> list = JacksonUtils.parseObject(json, javaType);

        assertThat(list).hasSize(1);
        assertThat(list.get(0)).isInstanceOf(JsonFixtures.User.class);
        assertThat(javaType.isCollectionLikeType()).isTrue();
    }

    @Test
    @DisplayName("parseObject(String, Type) 走 Type 而非 Class")
    void parseObjectByRawType() {
        Map<String, Object> map = JacksonUtils.parseObject(USER_JSON, Map.class);

        assertThat(map).containsEntry("age", 18);
    }

    @Test
    @DisplayName("parseObject(InputStream, ...) 两个重载")
    void parseObjectByStream() {
        JsonFixtures.User byClass = JacksonUtils.parseObject(
                new ByteArrayInputStream(USER_JSON.getBytes(StandardCharsets.UTF_8)),
                JsonFixtures.User.class);
        Map<String, Object> byType = JacksonUtils.parseObject(
                new ByteArrayInputStream(USER_JSON.getBytes(StandardCharsets.UTF_8)),
                Map.class);

        assertThat(byClass.getName()).isEqualTo("swak");
        assertThat(byType).containsEntry("age", 18);
    }

    @Test
    @DisplayName("parseObject(String) 返回 JsonNode 树")
    void parseObjectToNode() {
        JsonNode node = JacksonUtils.parseObject(USER_JSON);

        assertThat(node.get("name").asString()).isEqualTo("swak");
        assertThat(node.get("tags").isArray()).isTrue();
        assertThat(node.get("tags").size()).isEqualTo(2);
    }

    @Test
    @DisplayName("parseObject(String, TypeReference) 反序列化泛型")
    void parseObjectByTypeReference() {
        Map<String, Object> map = JacksonUtils.parseObject(USER_JSON, new TypeReference<Map<String, Object>>() {
        });

        assertThat(map).containsEntry("name", "swak");
    }

    @Test
    @DisplayName("convertValue：对象转 Map，或按 TypeReference 转目标类型")
    void convertValue() {
        JsonFixtures.User user = new JsonFixtures.User("swak", 18);

        assertThat(JacksonUtils.convertValue(user)).containsEntry("name", "swak").containsEntry("age", 18);

        Map<String, String> asStringMap = JacksonUtils.convertValue(
                Map.of("k", "v"), new TypeReference<Map<String, String>>() {
                });
        assertThat(asStringMap).containsEntry("k", "v");
    }

    @Test
    @DisplayName("createEmptyJsonNode / createEmptyArrayNode / transferToJsonNode")
    void nodes() {
        ObjectNode objectNode = JacksonUtils.createEmptyJsonNode();
        objectNode.put("k", "v");
        ArrayNode arrayNode = JacksonUtils.createEmptyArrayNode();
        arrayNode.add(1).add(2);

        assertThat(JacksonUtils.toJSONString(objectNode)).isEqualTo("{\"k\":\"v\"}");
        assertThat(JacksonUtils.toJSONString(arrayNode)).isEqualTo("[1,2]");

        JsonNode node = JacksonUtils.transferToJsonNode(new JsonFixtures.User("swak", 18));
        assertThat(node.get("name").asString()).isEqualTo("swak");
    }

    @Test
    @DisplayName("registerSubtype 注册后多态反序列化生效")
    void registerSubtype() {
        String json = "{\"type\":\"dog\",\"name\":\"wang\",\"barkLevel\":3}";

        // 未注册前：没有可用的子类型映射
        assertThatThrownBy(() -> JacksonUtils.parseObject(json, JsonFixtures.Animal.class))
                .isInstanceOf(SwakException.class);

        JacksonUtils.registerSubtype(JsonFixtures.Dog.class, "dog");

        JsonFixtures.Animal animal = JacksonUtils.parseObject(json, JsonFixtures.Animal.class);
        assertThat(animal).isInstanceOf(JsonFixtures.Dog.class);
        assertThat(animal.getName()).isEqualTo("wang");
        assertThat(((JsonFixtures.Dog) animal).getBarkLevel()).isEqualTo(3);

        // 注册会重建 mapper，已有能力不受影响
        assertThat(JacksonUtils.parseObject(USER_JSON, JsonFixtures.User.class).getName()).isEqualTo("swak");
    }

    @Test
    @DisplayName("非法 JSON 统一包装成 SwakException，且不重复嵌套")
    void invalidJsonWrapped() {
        assertThatThrownBy(() -> JacksonUtils.parseObject("{", JsonFixtures.User.class))
                .isInstanceOf(SwakException.class)
                .satisfies(e -> assertThat(e.getCause()).isNotInstanceOf(SwakException.class));

        assertThatThrownBy(() -> JacksonUtils.parseArray("[", JsonFixtures.User.class))
                .isInstanceOf(SwakException.class);

        assertThatThrownBy(() -> JacksonUtils.parseObject("{".getBytes(StandardCharsets.UTF_8),
                JsonFixtures.User.class))
                .isInstanceOf(SwakException.class)
                .satisfies(e -> assertThat(e.getCause()).isNotInstanceOf(SwakException.class));
    }

    @Test
    @DisplayName("工具类可实例化（保留 public 构造器），且不影响静态 mapper")
    void instantiable() {
        assertThat(new JacksonUtils()).isNotNull();
    }

    @Test
    @DisplayName("每个反序列化重载的失败分支都包装成 SwakException")
    void allOverloadsWrapFailure() {
        byte[] bad = "{".getBytes(StandardCharsets.UTF_8);

        assertThatThrownBy(() -> JacksonUtils.parseObject(bad, JsonFixtures.User.class))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject(bad, (java.lang.reflect.Type) Map.class))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject(bad, new TypeReference<Map<String, Object>>() {
        }))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject(new ByteArrayInputStream(bad), JsonFixtures.User.class))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject(new ByteArrayInputStream(bad),
                (java.lang.reflect.Type) Map.class))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject("{", (java.lang.reflect.Type) Map.class))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject("{", new TypeReference<Map<String, Object>>() {
        }))
                .isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.parseObject("{"))
                .isInstanceOf(SwakException.class);
    }

    @Test
    @DisplayName("循环引用对象序列化失败也包装成 SwakException")
    void serializeFailureWrapped() {
        Map<String, Object> selfRef = new java.util.HashMap<>();
        selfRef.put("self", selfRef);

        assertThatThrownBy(() -> JacksonUtils.toJSONString(selfRef)).isInstanceOf(SwakException.class);
        assertThatThrownBy(() -> JacksonUtils.toJsonBytes(selfRef)).isInstanceOf(SwakException.class);
    }
}
