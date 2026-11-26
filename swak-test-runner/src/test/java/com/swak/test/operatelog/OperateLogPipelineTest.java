package com.swak.test.operatelog;

import com.alibaba.fastjson2.JSON;
import com.swak.common.dto.CarrierValue;
import com.swak.common.dto.Response;
import com.swak.operatelog.DefaultLogOperationSource;
import com.swak.operatelog.OperateLogAnnotationBeanPostProcessor;
import com.swak.operatelog.OperateLogAnnotationParser;
import com.swak.operatelog.OperateLogEventHandler;
import com.swak.operatelog.OperateLogInterceptor;
import com.swak.operatelog.OperateLogProducer;
import com.swak.operatelog.OperateLogService;
import com.swak.operatelog.SimpleOperateLogServiceImpl;
import com.swak.operatelog.annotation.LogScopeEnum;
import com.swak.operatelog.annotation.OperateDataLog;
import com.swak.operatelog.annotation.OperateLog;
import com.swak.operatelog.annotation.OperateLogContext;
import com.swak.operatelog.annotation.OperateLogOperation;
import com.swak.operatelog.common.PropertyPreExcludeFilter;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 操作日志的采集链路：注解解析 → 批量队列 → disruptor 生产消费。
 * <p>
 * 队列与定时任务都是真实对象（disruptor 只在生产者用例里起一次），日志落地用 mock service 断言批次大小。
 */
@DisplayName("操作日志采集链路")
class OperateLogPipelineTest {

    @Test
    @DisplayName("注解解析：方法级 @OperateLog 转成操作定义，类级无定义")
    void parseAnnotations() throws Exception {
        OperateLogAnnotationParser parser = new OperateLogAnnotationParser();
        assertThat(parser.parseAnnotations(AnnotatedService.class)).isEmpty();
        assertThat(parser.isCandidateClass(AnnotatedService.class)).isTrue();
        assertThat(parser.isCandidateClass(String.class)).isFalse();

        Method method = AnnotatedService.class.getMethod("save", String.class);
        Collection<OperateLogOperation> operations = parser.parseAnnotations(method, AnnotatedService.class);
        assertThat(operations).hasSize(1);
        OperateLogOperation operation = operations.iterator().next();
        assertThat(operation.getModule()).isEqualTo("user");
        assertThat(operation.getOperateType()).isEqualTo("save");
        assertThat(operation.getContent()).isEqualTo("保存用户 #a0");
        assertThat(operation.isLogArgs()).isTrue();
        assertThat(operation.isLogResult()).isTrue();
        assertThat(operation.getLogScope()).isEqualTo(LogScopeEnum.ALL);

        Method plain = AnnotatedService.class.getMethod("plain");
        assertThat(parser.parseAnnotations(plain, AnnotatedService.class)).isEmpty();
    }

    @Test
    @DisplayName("操作源：Object 方法直接返回 null，结果按方法缓存")
    void operationSourceCache() throws Exception {
        DefaultLogOperationSource source = new DefaultLogOperationSource(new OperateLogAnnotationParser());

        assertThat(source.getBasicOperations(Object.class.getMethod("toString"), AnnotatedService.class)).isNull();

        Method annotated = AnnotatedService.class.getMethod("save", String.class);
        Collection<OperateLogOperation> first = source.getBasicOperations(annotated, AnnotatedService.class);
        Collection<OperateLogOperation> second = source.getBasicOperations(annotated, AnnotatedService.class);
        assertThat(first).hasSize(1);
        assertThat(second).isSameAs(first);

        Method plain = AnnotatedService.class.getMethod("plain");
        // 首次计算返回空集合（未命中缓存），第二次命中 NULL 标记返回 null
        assertThat(source.getBasicOperations(plain, AnnotatedService.class)).isEmpty();
        assertThat(source.getBasicOperations(plain, AnnotatedService.class)).isNull();

        source.afterSingletonsInstantiated();
        source.setAnnotationParser(new OperateLogAnnotationParser());
    }

    @Test
    @DisplayName("方法级没有注解时回落到类级定义")
    void operationSourceFallsBackToClassLevel() throws Exception {
        OperateLogAnnotationParser parser = mock(OperateLogAnnotationParser.class);
        when(parser.parseAnnotations(any(Method.class), any())).thenReturn(null);
        OperateLogOperation classLevel = new OperateLogOperation().setModule("class-level");
        when(parser.parseAnnotations(AnnotatedService.class)).thenReturn(List.of(classLevel));

        DefaultLogOperationSource source = new DefaultLogOperationSource(parser);
        Method plain = AnnotatedService.class.getMethod("plain");
        assertThat(source.getBasicOperations(plain, AnnotatedService.class)).containsExactly(classLevel);
    }

    @Test
    void beanPostProcessor() {
        OperateLogAnnotationBeanPostProcessor empty = new OperateLogAnnotationBeanPostProcessor();
        assertThat(empty.getAnnotationAdvice()).isNull();

        OperateLogInterceptor interceptor = new OperateLogInterceptor();
        OperateLogAnnotationBeanPostProcessor withInterceptor = new OperateLogAnnotationBeanPostProcessor(interceptor);
        assertThat(withInterceptor.getAnnotationAdvice()).isSameAs(interceptor);
    }

    @Test
    @DisplayName("事件处理器：队列满 10 条时整批提交，且当前事件不会丢")
    void eventHandlerBatches() throws Exception {
        OperateLogService service = mock(OperateLogService.class);
        OperateLogEventHandler handler = new OperateLogEventHandler(service);
        try {
            for (int i = 0; i < 9; i++) {
                handler.onEvent(event(log("job-" + i)));
            }
            // 未到阈值只入队，不提交
            verify(service, times(0)).addOperationLogs(anyList());

            // 第 10 条入队后达到阈值，整批 10 条一起提交（当前这条不能被丢掉）
            handler.onEvent(event(log("job-9")));

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<OperateDataLog>> captor = ArgumentCaptor.forClass(List.class);
            verify(service).addOperationLogs(captor.capture());
            assertThat(captor.getValue()).hasSize(10);
            assertThat(captor.getValue()).extracting(OperateDataLog::getContent)
                    .contains("job-0", "job-9");
        } finally {
            handler.close();
        }
    }

    @Test
    @DisplayName("定时任务：到点把积压日志批量提交，关闭后停止")
    void logRecordTaskFlushes() throws Exception {
        OperateLogService service = mock(OperateLogService.class);
        OperateLogEventHandler handler = new OperateLogEventHandler(service);
        try {
            handler.onEvent(event(log("a")));
            handler.onEvent(event(log("b")));
            verify(service, times(0)).addOperationLogs(anyList());

            Object task = ReflectionTestUtils.getField(handler, "logRecordTask");
            assertThat(task).isNotNull();
            ReflectionTestUtils.invokeMethod(task, "invoke");

            @SuppressWarnings("unchecked")
            ArgumentCaptor<List<OperateDataLog>> captor = ArgumentCaptor.forClass(List.class);
            verify(service).addOperationLogs(captor.capture());
            assertThat(captor.getValue()).extracting(OperateDataLog::getContent).containsExactly("a", "b");

            // 队列已空，再跑一次不提交
            ReflectionTestUtils.invokeMethod(task, "invoke");
            verify(service, times(1)).addOperationLogs(anyList());
        } finally {
            handler.close();
            assertThat(ReflectionTestUtils.getField(handler, "logRecordTask")).isNull();
            // 未启动过定时任务的实例关闭时也不能 NPE
            new OperateLogEventHandler(service).close();
        }
    }

    @Test
    @DisplayName("生产者：未开启日志时不起 disruptor，开启后补全创建时间与用户")
    void producerLifecycle() {
        OperateLogService disabled = mock(OperateLogService.class);
        when(disabled.isOperateLogEnabled()).thenReturn(false);
        OperateLogProducer disabledProducer = new OperateLogProducer(disabled);
        disabledProducer.startWork();
        assertThat(ReflectionTestUtils.getField(disabledProducer, "disruptor")).isNull();
        // 开关关闭时投递消息只是丢弃，不能因为 ringBuffer 为 null 抛 NPE
        disabledProducer.sendLogMessage(log("dropped"));
        disabledProducer.close();

        OperateLogService enabled = mock(OperateLogService.class);
        when(enabled.isOperateLogEnabled()).thenReturn(true);
        doAnswer(invocation -> {
            OperateLogContext context = invocation.getArgument(0);
            context.setUserId("user-9");
            return null;
        }).when(enabled).preHandle(any());

        OperateLogProducer producer = new OperateLogProducer(enabled);
        try {
            producer.startWork();
            assertThat(ReflectionTestUtils.getField(producer, "disruptor")).isNotNull();

            OperateDataLog dataLog = log("send");
            producer.sendLogMessage(dataLog);
            assertThat(dataLog.getCreateTime()).isNotNull();
            assertThat(dataLog.getUserId()).isEqualTo("user-9");
            assertThat(dataLog.getContextHolder()).isNotNull();
        } finally {
            producer.close();
        }
    }

    @Test
    @DisplayName("生产者：预处理抛异常时只记日志，事件仍会发布")
    void producerSwallowsPreHandleFailure() {
        OperateLogService service = mock(OperateLogService.class);
        when(service.isOperateLogEnabled()).thenReturn(true);
        doThrow(new IllegalStateException("context broken")).when(service).preHandle(any());

        OperateLogProducer producer = new OperateLogProducer(service);
        try {
            producer.startWork();
            // 不抛出即通过：槽位先落值，finally 里 publish 的不会是空事件
            producer.sendLogMessage(log("boom"));
            producer.sendLogMessage(log("after"));
        } finally {
            producer.close();
        }
    }

    @Test
    @DisplayName("空事件被跳过，不会打死消费线程")
    void eventHandlerSkipsEmptyEvent() throws Exception {
        OperateLogService service = mock(OperateLogService.class);
        OperateLogEventHandler handler = new OperateLogEventHandler(service);
        try {
            handler.onEvent(null);
            handler.onEvent(new CarrierValue<>());
            verify(service, times(0)).addOperationLogs(anyList());
        } finally {
            handler.close();
        }
    }

    @Test
    @DisplayName("默认实现直接返回成功，上下文按 key 存取")
    void simpleServiceAndContext() {
        SimpleOperateLogServiceImpl service = new SimpleOperateLogServiceImpl();
        assertThat(service.addOperationLogs(List.of(log("x"))).isSuccess()).isTrue();
        assertThat(service.isOperateLogEnabled()).isTrue();
        service.preHandle(new OperateLogContext());

        OperateLogContext context = new OperateLogContext();
        // MapBean.getString 对缺失 key 返回空串
        assertThat(context.getUserId()).isEmpty();
        context.setUserId("u-1");
        assertThat(context.getUserId()).isEqualTo("u-1");
    }

    @Test
    @DisplayName("属性过滤器按名字排除密码类字段")
    void propertyPreExcludeFilter() {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("name", "tom");
        payload.put("password", "123456");
        payload.put("oldPassword", "654321");

        String filtered = JSON.toJSONString(payload,
                new PropertyPreExcludeFilter("password", "oldPassword"));
        assertThat(filtered).contains("tom").doesNotContain("123456", "654321");

        assertThat(JSON.toJSONString(payload, new PropertyPreExcludeFilter())).contains("123456");
    }

    @Test
    @DisplayName("日志范围枚举三态判定")
    void logScopeEnum() {
        assertThat(LogScopeEnum.isALL(LogScopeEnum.ALL)).isTrue();
        assertThat(LogScopeEnum.isALL(LogScopeEnum.FAIL)).isFalse();
        assertThat(LogScopeEnum.isFail(LogScopeEnum.FAIL)).isTrue();
        assertThat(LogScopeEnum.isFail(null)).isFalse();
        assertThat(LogScopeEnum.isSuccess(LogScopeEnum.SUCCESS)).isTrue();
        assertThat(LogScopeEnum.isSuccess(LogScopeEnum.ALL)).isFalse();
    }

    @Test
    @DisplayName("生产者的值载体可以被复用")
    void carrierValue() {
        AtomicReference<CarrierValue<OperateDataLog>> holder = new AtomicReference<>(OperateLogProducer.EVENT_FACTORY.newInstance());
        holder.get().setValue(log("first"));
        assertThat(holder.get().getValue().getContent()).isEqualTo("first");
    }

    private static OperateDataLog log(String content) {
        return new OperateDataLog().setContent(content);
    }

    private static CarrierValue<OperateDataLog> event(OperateDataLog dataLog) {
        CarrierValue<OperateDataLog> carrier = new CarrierValue<>();
        carrier.setValue(dataLog);
        return carrier;
    }

    static class AnnotatedService {
        @OperateLog(module = "user", operateType = "save", content = "保存用户 #a0")
        public Response<Void> save(String name) {
            return Response.success();
        }

        public Response<Void> plain() {
            return Response.success();
        }
    }
}
