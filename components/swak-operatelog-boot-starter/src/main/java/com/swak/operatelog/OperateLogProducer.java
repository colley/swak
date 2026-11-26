package com.swak.operatelog;

import com.lmax.disruptor.EventFactory;
import com.lmax.disruptor.RingBuffer;
import com.lmax.disruptor.TimeoutException;
import com.lmax.disruptor.dsl.Disruptor;
import com.swak.common.dto.CarrierValue;
import com.swak.common.util.NamedThreadFactory;
import com.swak.operatelog.annotation.OperateDataLog;
import com.swak.operatelog.annotation.OperateLogContext;
import lombok.extern.slf4j.Slf4j;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.Date;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 *OperateLogProducer
 * @author colley.ma
 * @version v1.0
 * @since 2024/3/11 15:19
 **/
@Slf4j
public class OperateLogProducer {
    public final static EventFactory<CarrierValue<OperateDataLog>> EVENT_FACTORY = () -> new CarrierValue<>();
    private static int maxActive = 2;
    private static int cacheRatio = 256;
    private final OperateLogEventHandler operateLogEventHandler;
    private final OperateLogService operateLogService;
    private Disruptor<CarrierValue<OperateDataLog>> disruptor;
    private RingBuffer<CarrierValue<OperateDataLog>> recordContainer;

    private final AtomicBoolean started = new AtomicBoolean(false);

    public OperateLogProducer(OperateLogService operateLogService) {
        this.operateLogService = operateLogService;
        this.operateLogEventHandler = new OperateLogEventHandler(operateLogService);
    }

    public void close() {
        // 未开启日志时 startWork 会直接返回，disruptor 从未创建
        if (this.disruptor != null) {
            try {
                // 无参 shutdown 会一直等 ringBuffer 排空；消费线程异常退出后就永久阻塞在关机钩子里
                this.disruptor.shutdown(2, TimeUnit.SECONDS);
            } catch (TimeoutException e) {
                log.warn("[Swak-OpLog] disruptor shutdown timeout", e);
            }
        }
        operateLogEventHandler.close();
    }

    public void startWork() {
        if (!operateLogService.isOperateLogEnabled()) {
            return;
        }
        if (started.compareAndSet(false, true)) {
            //未开启日志记录
            this.disruptor = new Disruptor<>(
                    EVENT_FACTORY,
                    BigDecimal.valueOf(maxActive).pow(BigDecimal.valueOf(1.0).intValue()).intValue()
                            * cacheRatio, new NamedThreadFactory("SOperate-Log", true));
            this.disruptor.handleEventsWithWorkerPool(operateLogEventHandler);
            this.recordContainer = disruptor.getRingBuffer();
            this.disruptor.start();
            Runtime.getRuntime().addShutdownHook(new Thread(this::close));
        }
    }

    public void sendLogMessage(OperateDataLog message) {
        if (recordContainer == null) {
            // 开关可能运行期才打开（按角色控制），这里补一次启动；仍然关闭则直接丢弃
            startWork();
            if (recordContainer == null) {
                log.debug("[Swak-OpLog] operate log disabled, message dropped");
                return;
            }
        }
        long next = recordContainer.next();
        try {
            // 先落值再补上下文：preHandle 抛异常时 finally 仍会 publish，
            // 若此时槽位还是空的，消费端 offer(null) 会 NPE，把 disruptor 工作线程直接打死
            CarrierValue<OperateDataLog> eventContainer = recordContainer.get(next);
            eventContainer.setValue(message);
            OperateLogContext contextHolder = new OperateLogContext();
            operateLogService.preHandle(contextHolder);
            message.setCreateTime(new Date());
            message.setUserId(contextHolder.getUserId());
            message.setContextHolder(contextHolder);
        } catch (Throwable e) {
            log.error("[Swak-OpLog] LogEventProducer error", e);
        }finally {
            recordContainer.publish(next);
        }
    }
}

