package com.swak.operatelog;

import com.swak.common.dto.Response;
import com.swak.common.enums.BasicErrCode;
import com.swak.common.exception.ArgumentException;
import com.swak.common.exception.BizException;
import com.swak.operatelog.annotation.LogScopeEnum;
import com.swak.operatelog.annotation.OperateDataLog;
import com.swak.operatelog.annotation.OperateLog;
import org.aopalliance.intercept.MethodInvocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.NoSuchBeanDefinitionException;
import org.springframework.beans.factory.BeanFactory;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.validation.BindingResult;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * {@link OperateLogInterceptor} 主流程用例。
 * <p>
 * 放在被测同包是为了直接调用 {@code protected} 的 {@code execute(...)}；日志出口
 * {@link OperateLogProducer} 用 mock 替换，避免合跑时 disruptor 线程与 15s 定时刷盘把断言拖成异步。
 */
@DisplayName("操作日志拦截器")
class OperateLogInterceptorTest {

    private final SampleService target = new SampleService();

    private OperateLogService service;
    private OperateLogProducer producer;
    private OperateLogInterceptor interceptor;
    private ArgumentCaptor<OperateDataLog> logCaptor;

    @BeforeEach
    void setUp() {
        service = mock(OperateLogService.class);
        when(service.isOperateLogEnabled()).thenReturn(true);
        producer = mock(OperateLogProducer.class);
        logCaptor = ArgumentCaptor.forClass(OperateDataLog.class);

        interceptor = newInterceptor(service, producer);
    }

    @AfterEach
    void clearRequest() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    @DisplayName("成功响应：记录模块、内容、参数、结果与耗时")
    void logsSuccessfulInvocation() throws Throwable {
        Order order = new Order("order-1", "pwd", "secret");
        Object result = invoke("create", new Object[]{"order-1", "pwd"}, Response.success(order), null);

        assertThat(result).isInstanceOf(Response.class);
        verify(producer).sendLogMessage(logCaptor.capture());
        OperateDataLog dataLog = logCaptor.getValue();

        assertThat(dataLog.getModule()).isEqualTo("order");
        assertThat(dataLog.getOperateType()).isEqualTo("create");
        assertThat(dataLog.getContent()).isEqualTo("创建订单 order-1");
        assertThat(dataLog.getJavaMethod()).contains("SampleService.create(String,String)");
        assertThat(dataLog.getCostTime()).isNotNull().isGreaterThanOrEqualTo(0L);
        assertThat(dataLog.getResultCode()).isEqualTo(BasicErrCode.SUCCESS.getCode());
        assertThat(dataLog.getStartTime()).isNotNull();
        // 默认脱敏字段（password）不落库
        assertThat(dataLog.getJavaMethodArgs()).contains("order-1").doesNotContain("pwd");
        assertThat(dataLog.getResultData()).contains("order-1").doesNotContain("pwd");
    }

    @Test
    @DisplayName("logArgs / logResult 关闭时对应字段为空，excludeField 追加脱敏")
    void respectsLogArgsAndExcludeField() throws Throwable {
        invoke("query", new Object[]{"order-1"}, Response.success(new Order("order-1", "pwd", "s1")), null);
        verify(producer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getJavaMethodArgs()).isNull();
        assertThat(logCaptor.getValue().getResultData()).isNull();

        invoke("delete", new Object[]{"order-1"}, Response.success(new Order("order-1", "pwd", "s1")), null);
        verify(producer, times(2)).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getResultData()).contains("order-1").doesNotContain("s1", "pwd");
    }

    @Test
    @DisplayName("日志范围与结果不匹配时不记录")
    void skipsWhenLogScopeMismatch() throws Throwable {
        // 只记失败的任务，成功时不记
        invoke("createForFailScope", new Object[]{"order-1"}, Response.success(new Order("order-1")), null);
        verifyNoInteractions(producer);

        // 只记成功的任务，失败时不记
        invoke("createForSuccessScope", new Object[]{"order-1"},
                Response.fail(BasicErrCode.BIZ_ERROR.getCode(), "库存不足"), null);
        verifyNoInteractions(producer);

        // 范围匹配（ALL）时失败也记
        invoke("create", new Object[]{"order-1", "pwd"}, Response.fail(500, "boom"), null);
        verify(producer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getResultCode()).isEqualTo(500);
        assertThat(logCaptor.getValue().getResultMsg()).isEqualTo("boom");
    }

    @Test
    @DisplayName("业务异常记录 errCode 与根因消息，并原样抛出")
    void logsBusinessException() {
        BizException error = new BizException(1001, "库存不足");
        assertThatThrownBy(() -> invoke("create", new Object[]{"order-1", "pwd"}, null, error))
                .isSameAs(error);

        verify(producer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getResultCode()).isEqualTo(1001);
        assertThat(logCaptor.getValue().getResultMsg()).contains("库存不足");
        assertThat(logCaptor.getValue().getContent()).isEqualTo("创建订单 order-1");
    }

    @Test
    @DisplayName("非业务异常记为 BIZ_ERROR，且只记成功的任务吞掉异常日志")
    void logsPlainException() throws Throwable {
        assertThatThrownBy(() -> invoke("create", new Object[]{"order-1", "pwd"}, null,
                new IllegalStateException("db down"))).hasMessage("db down");
        verify(producer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getResultCode()).isEqualTo(BasicErrCode.BIZ_ERROR.getCode());
        assertThat(logCaptor.getValue().getResultMsg()).contains("db down");

        // logScope=SUCCESS 的异常不进日志
        OperateLogProducer freshProducer = mock(OperateLogProducer.class);
        OperateLogInterceptor fresh = newInterceptor(service, freshProducer);
        assertThatThrownBy(() -> invokeOn(fresh, "createForSuccessScope", new Object[]{"order-1"},
                null, new IllegalStateException("boom"))).hasMessage("boom");
        verifyNoInteractions(freshProducer);
    }

    @Test
    @DisplayName("operateType 为空时由 @RequestMapping 推导，优先 POST/PUT/DELETE")
    void derivesOperateTypeFromRequestMapping() throws Throwable {
        assertOperateType("postApi", "POST");
        assertOperateType("getApi", "GET");
        assertOperateType("mixedApi", "PUT");
        assertOperateType("otherApi", "HEAD");
        assertOperateType("noMappingApi", null);
    }

    @Test
    @DisplayName("请求上下文存在时补全 method / uri / ip / userAgent")
    void fillsRequestFields() throws Throwable {
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/api/order");
        request.addHeader("User-Agent", "JUnit/5");
        request.addHeader("X-Forwarded-For", "10.1.2.3, 192.168.0.1");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));

        invoke("create", new Object[]{"order-1", "pwd"}, Response.success(new Order("order-1")), null);
        verify(producer).sendLogMessage(logCaptor.capture());
        OperateDataLog dataLog = logCaptor.getValue();
        assertThat(dataLog.getRequestMethod()).isEqualTo("POST");
        assertThat(dataLog.getRequestUrl()).isEqualTo("/api/order");
        assertThat(dataLog.getUserIp()).isEqualTo("10.1.2.3");
        assertThat(dataLog.getUserAgent()).isEqualTo("JUnit/5");
    }

    @Test
    @DisplayName("文件、绑定结果等参数标记为 ignore，null 参数不丢日志")
    void ignoresServletArgsAndNullValue() throws Throwable {
        MultipartFile file = mock(MultipartFile.class);
        BindingResult bindingResult = mock(BindingResult.class);
        List<MultipartFile> files = new ArrayList<>();
        files.add(file);
        Map<String, MultipartFile> fileMap = new LinkedHashMap<>();
        fileMap.put("avatar", file);

        invoke("upload", new Object[]{file, bindingResult, files, fileMap, null, new Object[]{file}},
                Response.success("ok"), null);
        // null 参数不会让整条日志丢失（isIgnoreArgs 曾经直接 NPE 被兜底 catch 吞掉）
        verify(producer).sendLogMessage(logCaptor.capture());
        String args = logCaptor.getValue().getJavaMethodArgs();
        assertThat(args).contains("[ignore]").doesNotContain("Mock for");
    }

    @Test
    @DisplayName("内容表达式解析失败或返回空时不影响原流程")
    void toleratesBadContentExpression() throws Throwable {
        invoke("badContent", new Object[]{"order-1"}, Response.success("ok"), null);
        verify(producer).sendLogMessage(logCaptor.capture());
        // 求值失败后保留原始配置，不把异常抛给业务
        assertThat(logCaptor.getValue().getContent()).isEqualTo("查不到 #a9");

        OperateLogProducer second = mock(OperateLogProducer.class);
        OperateLogInterceptor fresh = newInterceptor(service, second);
        invokeOn(fresh, "blankContent", new Object[]{"order-1"}, Response.success("ok"), null);
        verify(second).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getContent()).isEmpty();
    }

    @Test
    @DisplayName("服务未开启或未初始化时直接放行")
    void passesThroughWhenDisabled() throws Throwable {
        OperateLogService disabled = mock(OperateLogService.class);
        when(disabled.isOperateLogEnabled()).thenReturn(false);
        OperateLogProducer disabledProducer = mock(OperateLogProducer.class);
        OperateLogInterceptor disabledInterceptor = newInterceptor(disabled, disabledProducer);

        assertThat(invokeOn(disabledInterceptor, "create", new Object[]{"order-1", "pwd"},
                Response.success(new Order("order-1")), null)).isInstanceOf(Response.class);
        verifyNoInteractions(disabledProducer);

        // 未调用 afterSingletonsInstantiated（initialized=false）时同样放行
        OperateLogInterceptor notInitialized = new OperateLogInterceptor();
        assertThat(notInitialized.execute(() -> "raw", target, method("create"), new Object[]{"a", "b"}))
                .isEqualTo("raw");

        // 直接构造（带 service）的入口也要可用
        OperateLogInterceptor withService = new OperateLogInterceptor(disabled);
        assertThat(withService).isNotNull();
    }

    @Test
    @DisplayName("直接调用 execute 时异常未被包装，业务错误码照常落库")
    void logsRawExceptionFromDirectExecute() {
        BizException error = new BizException(1002, "下单失败");
        assertThatThrownBy(() -> interceptor.execute(() -> {
            throw error;
        }, target, method("create"), new Object[]{"order-1", "pwd"})).isSameAs(error);

        verify(producer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getResultCode()).isEqualTo(1002);
    }

    @Test
    @DisplayName("日志出口异常不外抛，业务结果照常返回")
    void toleratesProducerFailure() throws Throwable {
        doThrow(new IllegalStateException("queue closed")).when(producer).sendLogMessage(any());
        Object result = invoke("create", new Object[]{"order-1", "pwd"}, Response.success(new Order("order-1")), null);
        assertThat(result).isInstanceOf(Response.class);
        verify(producer).sendLogMessage(any());
    }

    @Test
    @DisplayName("单例就绪后从 BeanFactory 惰性取 service，缺失时只告警")
    void resolvesServiceFromBeanFactory() {
        OperateLogService lazy = mock(OperateLogService.class);
        BeanFactory beanFactory = mock(BeanFactory.class);
        when(beanFactory.getBean(OperateLogService.class)).thenReturn(lazy);

        OperateLogInterceptor fresh = new OperateLogInterceptor();
        fresh.setBeanFactory(beanFactory);
        fresh.afterSingletonsInstantiated();
        assertThat(ReflectionTestUtils.getField(fresh, "operateLogService")).isSameAs(lazy);

        BeanFactory empty = mock(BeanFactory.class);
        when(empty.getBean(OperateLogService.class))
                .thenThrow(new NoSuchBeanDefinitionException(OperateLogService.class));
        OperateLogInterceptor withoutService = new OperateLogInterceptor();
        withoutService.setBeanFactory(empty);
        withoutService.afterSingletonsInstantiated();
        assertThat(ReflectionTestUtils.getField(withoutService, "operateLogService")).isNull();
    }

    @Test
    @DisplayName("目标为空时直接报错")
    void requiresTarget() {
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getThis()).thenReturn(null);
        assertThatThrownBy(() -> interceptor.invoke(invocation))
                .isInstanceOf(ArgumentException.class)
                .hasMessageContaining("Target must not be null");
    }

    // ------------------------------------------------------------ helpers

    private static OperateLogInterceptor newInterceptor(OperateLogService service, OperateLogProducer producer) {
        OperateLogInterceptor result = new OperateLogInterceptor();
        result.setOperationSource(new DefaultLogOperationSource(new OperateLogAnnotationParser()));
        ReflectionTestUtils.setField(result, "operateLogService", service);
        ReflectionTestUtils.setField(result, "operateLogProducer", producer);
        result.afterSingletonsInstantiated();
        return result;
    }

    private Object invoke(String methodName, Object[] args, Object result, Throwable error) throws Throwable {
        return invokeOn(interceptor, methodName, args, result, error);
    }

    private Object invokeOn(OperateLogInterceptor target, String methodName, Object[] args,
                            Object result, Throwable error) throws Throwable {
        MethodInvocation invocation = mock(MethodInvocation.class);
        when(invocation.getThis()).thenReturn(this.target);
        when(invocation.getMethod()).thenReturn(method(methodName));
        when(invocation.getArguments()).thenReturn(args);
        if (error == null) {
            when(invocation.proceed()).thenReturn(result);
        } else {
            when(invocation.proceed()).thenThrow(error);
        }
        return target.invoke(invocation);
    }

    private void assertOperateType(String methodName, String expected) throws Throwable {
        OperateLogProducer localProducer = mock(OperateLogProducer.class);
        OperateLogInterceptor local = newInterceptor(service, localProducer);
        invokeOn(local, methodName, new Object[0], Response.success(), null);
        verify(localProducer).sendLogMessage(logCaptor.capture());
        assertThat(logCaptor.getValue().getOperateType()).isEqualTo(expected);
    }

    private static Method method(String name) {
        for (Method method : SampleService.class.getDeclaredMethods()) {
            if (method.getName().equals(name)) {
                return method;
            }
        }
        throw new IllegalArgumentException("no such method: " + name);
    }

    // ------------------------------------------------------------ fixtures

    record Order(String name, String password, String secret) {
        Order(String name) {
            this(name, null, null);
        }

        Order(String name, String password) {
            this(name, password, null);
        }
    }

    static class SampleService {
        @OperateLog(module = "order", operateType = "create", content = "'创建订单 ' + #a0")
        public Response<Order> create(String name, String password) {
            return Response.success(new Order(name, password));
        }

        @OperateLog(module = "order", operateType = "query", logArgs = false, logResult = false)
        public Response<Order> query(String name) {
            return Response.success(new Order(name));
        }

        @OperateLog(module = "order", operateType = "delete", excludeField = {"secret"})
        public Response<Order> delete(String name) {
            return Response.success(new Order(name));
        }

        @OperateLog(module = "order", operateType = "create", logScope = LogScopeEnum.FAIL)
        public Response<Order> createForFailScope(String name) {
            return Response.success(new Order(name));
        }

        @OperateLog(module = "order", operateType = "create", logScope = LogScopeEnum.SUCCESS)
        public Response<Order> createForSuccessScope(String name) {
            return Response.success(new Order(name));
        }

        @OperateLog(module = "order", operateType = "")
        @PostMapping("/order")
        public Response<Void> postApi() {
            return Response.success();
        }

        @OperateLog(module = "order", operateType = "")
        @GetMapping("/order")
        public Response<Void> getApi() {
            return Response.success();
        }

        @OperateLog(module = "order", operateType = "")
        @RequestMapping(value = "/order", method = {RequestMethod.GET, RequestMethod.PUT})
        public Response<Void> mixedApi() {
            return Response.success();
        }

        @OperateLog(module = "order", operateType = "")
        @RequestMapping(value = "/order", method = RequestMethod.HEAD)
        public Response<Void> otherApi() {
            return Response.success();
        }

        @OperateLog(module = "order", operateType = "")
        public Response<Void> noMappingApi() {
            return Response.success();
        }

        @OperateLog(module = "order", operateType = "upload")
        public Response<String> upload(MultipartFile file, BindingResult bindingResult,
                                       List<MultipartFile> files, Map<String, MultipartFile> fileMap,
                                       String remark, Object[] attachments) {
            return Response.success("ok");
        }

        @OperateLog(module = "order", operateType = "query", content = "查不到 #a9")
        public Response<String> badContent(String name) {
            return Response.success("ok");
        }

        @OperateLog(module = "order", operateType = "query", content = "")
        public Response<String> blankContent(String name) {
            return Response.success("ok");
        }
    }
}
