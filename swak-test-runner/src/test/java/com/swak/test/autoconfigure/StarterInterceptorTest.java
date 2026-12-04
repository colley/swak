package com.swak.test.autoconfigure;

import com.swak.autoconfigure.interceptor.SwakCompositeInterceptor;
import com.swak.autoconfigure.interceptor.SwakHttpInterceptor;
import com.swak.common.dto.RequestContext;
import com.swak.common.util.TraceIdUtil;
import com.swak.core.web.SwakInterceptor;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 请求链路上的两个拦截器：一个把 traceId / 用户 / 应用编码放进 RequestContext，
 * 一个负责把多个 SwakInterceptor 按优先级串起来并支持中断。
 */
class StarterInterceptorTest {

    @AfterEach
    void tearDown() {
        RequestContext.removeContext();
        TraceIdUtil.remove();
    }

    private static MockHttpServletResponse response() {
        return new MockHttpServletResponse();
    }

    // ---------------------------------------------------------------- HTTP 拦截器

    @Test
    @DisplayName("请求头没有 traceId 时按前缀生成一个")
    void generatesTraceId() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor("__UNSET__", "userId", "swak");
        MockHttpServletRequest request = new MockHttpServletRequest();

        assertThat(interceptor.preHandle(request, response())).isTrue();

        String traceId = RequestContext.getContext().getTraceId();
        assertThat(traceId).startsWith("swak_");
        assertThat(TraceIdUtil.getTraceId()).isEqualTo(traceId);
    }

    @Test
    @DisplayName("请求头带 traceId 时沿用，不重新生成")
    void reusesTraceId() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor("__UNSET__", "userId", "swak");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(TraceIdUtil.TRACE_ID, "upstream-trace");

        interceptor.preHandle(request, response());

        assertThat(RequestContext.getContext().getTraceId()).isEqualTo("upstream-trace");
        assertThat(TraceIdUtil.getTraceId()).isEqualTo("upstream-trace");
    }

    @Test
    @DisplayName("用户标识请求头会写入 RequestContext")
    void propagatesUserId() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor("__UNSET__", "userId", "swak");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("userId", "u-1001");

        interceptor.preHandle(request, response());

        assertThat(RequestContext.getUserId()).isEqualTo("u-1001");
    }

    @Test
    @DisplayName("默认构造读取 userId 头、traceId 用 swak 前缀")
    void defaultConstructorConfig() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor();
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader("userId", "u-2");

        interceptor.preHandle(request, response());

        assertThat(RequestContext.getUserId()).isEqualTo("u-2");
        assertThat(RequestContext.getContext().getTraceId()).startsWith("swak_");
    }

    @Test
    @DisplayName("没有用户标识头时保持为空，不写入脏值")
    void blankUserIdKeepsEmpty() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor();
        MockHttpServletRequest request = new MockHttpServletRequest();

        interceptor.preHandle(request, response());

        assertThat(RequestContext.getContext().getRequestUserId()).isNull();
    }

    @Test
    @DisplayName("trxId / appCode 参数进上下文，跨应用时开启融合过滤")
    void requestParameters() {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor("app-a", "userId", "swak");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("trxId", "t-1");
        request.addParameter("appCode", "app-b");

        interceptor.preHandle(request, response());

        RequestContext context = RequestContext.getContext();
        assertThat(context.getTrxId()).isEqualTo("t-1");
        assertThat(context.getRequestAppCode()).isEqualTo("app-b");
        assertThat(context.getSystemAppCode()).isEqualTo("app-a");
        assertThat(context.getEnableFusionFilter()).isTrue();
    }

    @Test
    @DisplayName("应用编码一致、未配置系统编码时都不开融合过滤")
    void fusionFilterOff() {
        SwakHttpInterceptor sameApp = new SwakHttpInterceptor("app-a", "userId", "swak");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addParameter("appCode", "APP-A");
        sameApp.preHandle(request, response());
        assertThat(RequestContext.getContext().getEnableFusionFilter()).isFalse();

        RequestContext.removeContext();
        SwakHttpInterceptor unset = new SwakHttpInterceptor("__UNSET__", "userId", "swak");
        MockHttpServletRequest other = new MockHttpServletRequest();
        other.addParameter("appCode", "app-b");
        unset.preHandle(other, response());
        assertThat(RequestContext.getContext().getEnableFusionFilter()).isFalse();
    }

    @Test
    @DisplayName("请求结束后清理上下文与 traceId")
    void afterCompletionClears() throws Exception {
        SwakHttpInterceptor interceptor = new SwakHttpInterceptor();
        MockHttpServletRequest request = new MockHttpServletRequest();
        interceptor.preHandle(request, response());

        interceptor.afterCompletion(request, response(), new Object(), null);

        assertThat(TraceIdUtil.getTraceId()).isEmpty();
        assertThat(RequestContext.getUserId()).isNull();
        assertThat(interceptor.priority()).isEqualTo(-5);
    }

    // ---------------------------------------------------------------- 组合拦截器

    private static SwakInterceptor recorder(List<String> calls, String name, int priority, boolean result) {
        return new SwakInterceptor() {
            @Override
            public boolean preHandle(jakarta.servlet.http.HttpServletRequest request,
                                     jakarta.servlet.http.HttpServletResponse response) {
                calls.add("pre:" + name);
                return result;
            }

            @Override
            public void postHandle(jakarta.servlet.http.HttpServletRequest request,
                                   jakarta.servlet.http.HttpServletResponse response) {
                calls.add("post:" + name);
            }

            @Override
            public void afterCompletion(jakarta.servlet.http.HttpServletRequest request,
                                        jakarta.servlet.http.HttpServletResponse response,
                                        Object handler, Exception ex) {
                calls.add("after:" + name);
            }

            @Override
            public int priority() {
                return priority;
            }
        };
    }

    @Test
    @DisplayName("委托按 priority 升序执行，任何一个返回 false 立即中断")
    void compositeOrderAndShortCircuit() throws Exception {
        List<String> calls = new ArrayList<>();
        SwakCompositeInterceptor composite = new SwakCompositeInterceptor();
        composite.setConfigurers(Arrays.asList(
                recorder(calls, "late", 200, true),
                recorder(calls, "early", 10, true)));

        assertThat(composite.preHandle(new MockHttpServletRequest(), response(), new Object())).isTrue();
        assertThat(calls).containsExactly("pre:early", "pre:late");

        calls.clear();
        SwakCompositeInterceptor blocking = new SwakCompositeInterceptor();
        blocking.setConfigurers(Arrays.asList(
                recorder(calls, "first", 1, false),
                recorder(calls, "second", 2, true)));
        assertThat(blocking.preHandle(new MockHttpServletRequest(), response(), new Object())).isFalse();
        assertThat(calls).containsExactly("pre:first");
    }

    @Test
    @DisplayName("postHandle 与 afterCompletion 全量转发")
    void compositeDelegation() throws Exception {
        List<String> calls = new ArrayList<>();
        SwakCompositeInterceptor composite = new SwakCompositeInterceptor();
        composite.setConfigurers(Arrays.asList(recorder(calls, "a", 20, true), recorder(calls, "b", 10, true)));

        composite.postHandle(new MockHttpServletRequest(), response(), new Object(), null);
        composite.afterCompletion(new MockHttpServletRequest(), response(), new Object(), null);

        assertThat(calls).containsExactly("post:b", "post:a", "after:b", "after:a");
    }

    @Test
    @DisplayName("没有委托时全部放行，空列表不会抛异常")
    void compositeWithoutDelegates() throws Exception {
        SwakCompositeInterceptor composite = new SwakCompositeInterceptor();
        composite.setConfigurers(null);
        composite.setConfigurers(Arrays.asList());

        assertThat(composite.preHandle(new MockHttpServletRequest(), response(), new Object())).isTrue();
        composite.postHandle(new MockHttpServletRequest(), response(), new Object(), null);
        composite.afterCompletion(new MockHttpServletRequest(), response(), new Object(), null);
    }
}
