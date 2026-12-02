package com.swak.test.dubbo;

import com.swak.common.dto.RequestContext;
import com.swak.common.util.TraceIdUtil;
import com.swak.dubbo.filter.DubboRequestFilter;
import org.apache.dubbo.common.URL;
import org.apache.dubbo.common.extension.ExtensionLoader;
import org.apache.dubbo.rpc.AppResponse;
import org.apache.dubbo.rpc.Filter;
import org.apache.dubbo.rpc.Invocation;
import org.apache.dubbo.rpc.Invoker;
import org.apache.dubbo.rpc.Result;
import org.apache.dubbo.rpc.RpcContext;
import org.apache.dubbo.rpc.RpcException;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * DubboRequestFilter 的透传链路：消费者侧把 RequestContext 写进附件，
 * 服务端侧再从附件还原 RequestContext 与 MDC。
 */
class DubboRequestFilterTest {

    private static final URL CONSUMER_URL =
            URL.valueOf("dubbo://127.0.0.1:20880/com.foo.DemoService?side=consumer");

    private static final URL PROVIDER_URL =
            URL.valueOf("dubbo://127.0.0.1:20880/com.foo.DemoService");

    private final DubboRequestFilter filter = new DubboRequestFilter();

    private Invoker<?> invoker;

    private Invocation invocation;

    private Result response;

    @BeforeEach
    void setUp() {
        resetContext();
        response = new AppResponse("ok");
        invoker = mock(Invoker.class);
        invocation = mock(Invocation.class);
        when(invoker.invoke(invocation)).thenReturn(response);
    }

    @AfterEach
    void tearDown() {
        resetContext();
    }

    private void resetContext() {
        RequestContext.removeContext();
        TraceIdUtil.remove();
        TraceIdUtil.setTracePre(null);
        RpcContext.removeContext();
        RpcContext.removeServerContext();
        RpcContext.removeClientAttachment();
    }

    private Result invokeOnConsumerSide() {
        RpcContext.getServiceContext().setUrl(CONSUMER_URL);
        return filter.invoke(invoker, invocation);
    }

    private Result invokeOnProviderSide() {
        RpcContext.getServiceContext().setUrl(PROVIDER_URL);
        return filter.invoke(invoker, invocation);
    }

    private String clientAttachment(String key) {
        return RpcContext.getClientAttachment().getAttachment(key);
    }

    private void serverAttachment(String key, String value) {
        RpcContext.getServerAttachment().setAttachment(key, value);
    }

    // ---------------------------------------------------------------- 消费者侧

    @Test
    @DisplayName("消费者侧没有 traceId 时按前缀生成，并放进附件")
    void consumerGeneratesTraceIdWhenAbsent() {
        TraceIdUtil.setTracePre("trc");

        assertThat(invokeOnConsumerSide()).isSameAs(response);

        String traceId = clientAttachment("traceId");
        assertThat(traceId).startsWith("trc_");
        assertThat(RequestContext.getContext().getTraceId()).isEqualTo(traceId);
        assertThat(clientAttachment("requestTime")).isNotBlank();
        assertThat(clientAttachment("upstreamTraceLevel")).isEqualTo("1");
    }

    @Test
    @DisplayName("消费者侧上下文为空时取 MDC 里已有的 traceId")
    void consumerUsesTraceIdFromMdc() {
        TraceIdUtil.setTraceId("from-mdc");

        invokeOnConsumerSide();

        assertThat(clientAttachment("traceId")).isEqualTo("from-mdc");
        assertThat(RequestContext.getContext().getTraceId()).isEqualTo("from-mdc");
    }

    @Test
    @DisplayName("消费者侧已有 traceId 时原样透传，并保留已有请求时间与主机名")
    void consumerKeepsExistingValues() {
        RequestContext context = RequestContext.getContext();
        context.setTraceId("keep-me");
        context.setRequestTime(123L);
        context.setRequestHostname("host-a");
        context.setTrxId("trx-9");
        context.setRequestUserId("u-1");
        context.setRequestLanguage("zh_CN");

        invokeOnConsumerSide();

        assertThat(clientAttachment("traceId")).isEqualTo("keep-me");
        assertThat(clientAttachment("requestTime")).isEqualTo("123");
        assertThat(clientAttachment("requestHostname")).isEqualTo("host-a");
        assertThat(clientAttachment("trxId")).isEqualTo("trx-9");
        assertThat(clientAttachment("requestUserId")).isEqualTo("u-1");
        assertThat(clientAttachment("requestLanguage")).isEqualTo("zh_CN");
    }

    @Test
    @DisplayName("消费者侧只有 traceId 时补齐请求时间与主机名")
    void consumerFillsMissingRequestTimeAndHostname() {
        RequestContext.getContext().setTraceId("only-trace");

        invokeOnConsumerSide();

        RequestContext context = RequestContext.getContext();
        assertThat(context.getRequestTime()).isNotNull().isPositive();
        assertThat(context.getRequestHostname()).isNotNull();
        assertThat(clientAttachment("requestTime")).isEqualTo(String.valueOf(context.getRequestTime()));
    }

    @Test
    @DisplayName("消费者侧 null 与空串字段不进附件")
    void consumerSkipsNullOrEmptyAttachments() {
        RequestContext context = RequestContext.getContext();
        context.setTraceId("t-1");
        context.setTrxId(null);
        context.setRequestUserId("");
        context.setRequestLanguage("en");

        invokeOnConsumerSide();

        assertThat(clientAttachment("trxId")).isNull();
        assertThat(clientAttachment("requestUserId")).isNull();
        assertThat(clientAttachment("requestLanguage")).isEqualTo("en");
    }

    // ---------------------------------------------------------------- 服务端侧

    @Test
    @DisplayName("服务端侧把附件还原到 RequestContext")
    void providerRestoresRequestContext() {
        serverAttachment("traceId", "trace-1");
        serverAttachment("trxId", "trx-1");
        serverAttachment("requestHostname", "consumer-host");
        serverAttachment("requestUserId", "user-1");
        serverAttachment("requestLanguage", "zh_CN");
        serverAttachment("requestTime", "1700000000123");
        serverAttachment("upstreamTraceLevel", "3");

        assertThat(invokeOnProviderSide()).isSameAs(response);

        RequestContext context = RequestContext.getContext();
        assertThat(context.getTraceId()).isEqualTo("trace-1");
        assertThat(context.getTrxId()).isEqualTo("trx-1");
        assertThat(context.getRequestHostname()).isEqualTo("consumer-host");
        assertThat(context.getRequestUserId()).isEqualTo("user-1");
        assertThat(context.getRequestLanguage()).isEqualTo("zh_CN");
        assertThat(context.getRequestTime()).isEqualTo(1700000000123L);
        assertThat(context.getUpstreamTraceLevel()).isEqualTo(3);
    }

    @Test
    @DisplayName("服务端侧没有附件时字段全空，调用照常返回")
    void providerWithoutAttachments() {
        assertThat(invokeOnProviderSide()).isSameAs(response);

        RequestContext context = RequestContext.getContext();
        assertThat(context.getTraceId()).isNull();
        assertThat(context.getRequestTime()).isNull();
        assertThat(context.getUpstreamTraceLevel()).isNull();
        assertThat(TraceIdUtil.getTraceId()).isEmpty();
    }

    @Test
    @DisplayName("服务端侧遇到非法数字只丢字段，不让业务调用失败")
    void providerIgnoresMalformedNumbers() {
        serverAttachment("traceId", "trace-1");
        serverAttachment("requestTime", "not-a-number");
        serverAttachment("upstreamTraceLevel", "99999999999999");

        assertThat(invokeOnProviderSide()).isSameAs(response);

        RequestContext context = RequestContext.getContext();
        assertThat(context.getTraceId()).isEqualTo("trace-1");
        assertThat(context.getRequestTime()).isNull();
        assertThat(context.getUpstreamTraceLevel()).isNull();
    }

    @Test
    @DisplayName("服务端侧把空白数字当成缺失")
    void providerTreatsBlankNumbersAsMissing() {
        serverAttachment("traceId", "trace-1");
        serverAttachment("requestTime", "   ");
        serverAttachment("upstreamTraceLevel", "");

        invokeOnProviderSide();

        assertThat(RequestContext.getContext().getRequestTime()).isNull();
        assertThat(RequestContext.getContext().getUpstreamTraceLevel()).isNull();
    }

    @Test
    @DisplayName("服务端侧把 traceId 写进 MDC 供业务与返回值使用，调用结束后清理")
    void providerPropagatesTraceIdToMdc() {
        serverAttachment("traceId", "trace-mdc");
        AtomicReference<String> seen = new AtomicReference<>();
        when(invoker.invoke(invocation)).thenAnswer(i -> {
            seen.set(TraceIdUtil.getTraceId());
            return response;
        });

        invokeOnProviderSide();

        assertThat(seen.get()).isEqualTo("trace-mdc");
        assertThat(TraceIdUtil.getTraceId()).isEmpty();
    }

    @Test
    @DisplayName("服务端侧调用结束后恢复线程上原有的 traceId")
    void providerRestoresPreviousMdcTraceId() {
        TraceIdUtil.setTraceId("outer-trace");
        serverAttachment("traceId", "inner-trace");
        AtomicReference<String> seen = new AtomicReference<>();
        when(invoker.invoke(invocation)).thenAnswer(i -> {
            seen.set(TraceIdUtil.getTraceId());
            return response;
        });

        invokeOnProviderSide();

        assertThat(seen.get()).isEqualTo("inner-trace");
        assertThat(TraceIdUtil.getTraceId()).isEqualTo("outer-trace");
    }

    @Test
    @DisplayName("服务端侧没有 traceId 时不动 MDC")
    void providerLeavesMdcUntouchedWithoutTraceId() {
        TraceIdUtil.setTraceId("outer-trace");

        invokeOnProviderSide();

        assertThat(TraceIdUtil.getTraceId()).isEqualTo("outer-trace");
    }

    @Test
    @DisplayName("业务抛异常时 MDC 仍恢复，异常继续上抛")
    void providerRestoresMdcOnFailure() {
        TraceIdUtil.setTraceId("outer-trace");
        serverAttachment("traceId", "inner-trace");
        when(invoker.invoke(invocation)).thenThrow(new RpcException("boom"));

        assertThatThrownBy(this::invokeOnProviderSide).isInstanceOf(RpcException.class);
        assertThat(TraceIdUtil.getTraceId()).isEqualTo("outer-trace");
    }

    @Test
    @DisplayName("服务端侧只读服务端附件，不被残留的客户端附件污染")
    void providerIgnoresStaleClientAttachments() {
        RpcContext.getClientAttachment().setAttachment("traceId", "stale-trace");
        serverAttachment("traceId", "fresh-trace");

        invokeOnProviderSide();

        assertThat(RequestContext.getContext().getTraceId()).isEqualTo("fresh-trace");
    }

    // ---------------------------------------------------------------- SPI 注册

    @Test
    @DisplayName("以 org.apache.dubbo.rpc.Filter 的 SPI 名称注册，并在两侧默认激活")
    void registeredAsDubboFilterSpi() {
        ExtensionLoader<Filter> loader = ExtensionLoader.getExtensionLoader(Filter.class);

        assertThat(loader.getExtension("dubboRequestFilter")).isInstanceOf(DubboRequestFilter.class);

        assertThat(loader.getActivateExtension(PROVIDER_URL, (String[]) null, "provider"))
                .anyMatch(DubboRequestFilter.class::isInstance);
        assertThat(loader.getActivateExtension(CONSUMER_URL, (String[]) null, "consumer"))
                .anyMatch(DubboRequestFilter.class::isInstance);

        List<Filter> all = loader.getActivateExtension(PROVIDER_URL, "dubboRequestFilter", "provider");
        assertThat(all).anyMatch(DubboRequestFilter.class::isInstance);
    }
}
