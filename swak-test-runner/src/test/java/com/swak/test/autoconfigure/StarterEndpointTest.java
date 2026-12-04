package com.swak.test.autoconfigure;

import com.swak.autoconfigure.controller.MonitorController;
import com.swak.autoconfigure.controller.SwakHealthCheckController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * starter 自带的两个运维接口：健康检查与 JVM 监控。
 * 监控接口直接读运行时 MXBean，这里只验证「能取到数据且结构不空」。
 */
class StarterEndpointTest {

    private final MonitorController monitor = new MonitorController();

    @Test
    @DisplayName("健康检查默认返回 pong")
    void healthCheck() {
        SwakHealthCheckController controller = new SwakHealthCheckController();

        assertThat(controller.ping(false, new MockHttpServletRequest())).isEqualTo("pong");
    }

    @Test
    @DisplayName("debug=true 时打印请求头后仍返回 pong")
    void healthCheckDebug() {
        SwakHealthCheckController controller = new SwakHealthCheckController();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("X-Trace", "abc");
        request.addHeader("X-User", "u1");

        assertThat(controller.ping(true, request)).isEqualTo("pong");
    }

    @Test
    @DisplayName("监控接口能取到 JVM 运行时数据")
    void monitorEndpoints() throws Exception {
        assertThat(monitor.memory()).isNotNull();
        assertThat(monitor.memoryPool()).isNotEmpty();
        assertThat(monitor.threads()).isNotEmpty();
        assertThat(monitor.runtime()).isNotNull();
        assertThat(monitor.garbage()).isNotEmpty();
        assertThat(monitor.classLoading()).isNotNull();
        assertThat(monitor.nioBufferPool()).isNotNull();
    }
}
