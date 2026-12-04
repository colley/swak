package com.swak.test.mybatis.segments;

import com.swak.common.exception.SwakException;
import com.swak.jdbc.metadata.SFunction;
import com.swak.jdbc.toolkit.LambdaUtils;
import com.swak.jdbc.toolkit.support.IdeaProxyLambdaMeta;
import com.swak.jdbc.toolkit.support.LambdaMeta;
import com.swak.jdbc.toolkit.support.ShadowLambdaMeta;
import com.swak.test.mybatis.fixture.UserEntity;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandleProxies;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.lang.reflect.Proxy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * lambda 元信息的三条解析路径：反射读 {@code writeReplace}、IDEA Evaluate 里的代理、序列化兜底。
 * <p>
 * 兜底路径（{@link ShadowLambdaMeta}）在正常 JVM 里走不到，一旦真走到又没有用例兜着，
 * 就会以「字段名解析成 null」的形式静默产出错误 SQL。
 */
@DisplayName("lambda 元信息")
class LambdaMetaTest {

    @Test
    @DisplayName("普通 lambda 走反射路径，字段名与实体类都能解析")
    void reflectLambda() {
        SFunction<UserEntity, Object> fn = UserEntity::getAge;

        LambdaMeta meta = LambdaUtils.extract(fn);
        assertThat(meta.getImplMethodName()).isEqualTo("getAge");
        assertThat(meta.getInstantiatedClass()).isEqualTo(UserEntity.class);
        assertThat(LambdaUtils.getName(fn)).isEqualTo("age");
        assertThat(LambdaUtils.getEntityClass(fn)).isEqualTo(UserEntity.class);
    }

    @Test
    @DisplayName("序列化兜底路径：ShadowLambdaMeta 从 SerializedLambda 里取方法名与实体类")
    void shadowLambda() {
        SFunction<UserEntity, Object> fn = UserEntity::getUserName;
        com.swak.jdbc.toolkit.support.SerializedLambda serialized =
                com.swak.jdbc.toolkit.support.SerializedLambda.extract(fn);

        assertThat(serialized.getImplMethodName()).isEqualTo("getUserName");
        assertThat(serialized.getCapturingClass()).isNotNull();
        assertThat(serialized.getInstantiatedMethodType()).startsWith("(L");

        ShadowLambdaMeta meta = new ShadowLambdaMeta(serialized);
        assertThat(meta.getImplMethodName()).isEqualTo("getUserName");
        assertThat(meta.getInstantiatedClass()).isEqualTo(UserEntity.class);
    }

    @Test
    @DisplayName("不可序列化的对象交给 extract 会包成 SwakException")
    void extractFailure() {
        java.io.Serializable broken = new java.io.Serializable() {
            private final Object notSerializable = new Object();
        };
        assertThatThrownBy(() -> com.swak.jdbc.toolkit.support.SerializedLambda.extract(broken))
                .isInstanceOf(SwakException.class);
    }

    /** IDEA 的 Evaluate 里 lambda 体就是一个静态方法，代理目标必须是「直接」方法句柄。 */
    static Object extractUserId(Object entity) {
        return ((UserEntity) entity).getAge();
    }

    @Test
    @DisplayName("IDEA 代理路径：MethodHandle 代理被识别为 IdeaProxyLambdaMeta")
    void ideaProxyLambda() throws Throwable {
        MethodHandle direct = MethodHandles.lookup().findStatic(LambdaMetaTest.class, "extractUserId",
                MethodType.methodType(Object.class, Object.class));

        @SuppressWarnings("unchecked")
        SFunction<UserEntity, Object> proxy = MethodHandleProxies.asInterfaceInstance(SFunction.class, direct);

        assertThat(proxy).isInstanceOf(Proxy.class);
        LambdaMeta meta = LambdaUtils.extract(proxy);
        assertThat(meta).isInstanceOf(IdeaProxyLambdaMeta.class);
        assertThat(meta.getImplMethodName()).isEqualTo("extractUserId");
        assertThat(meta.getInstantiatedClass()).isEqualTo(LambdaMetaTest.class);
        assertThat(meta.toString()).isEqualTo("LambdaMetaTest::extractUserId");
    }
}
