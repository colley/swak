package com.swak.dubbo.filter;

import com.swak.common.dto.RequestContext;
import com.swak.common.util.TraceIdUtil;
import org.apache.commons.lang3.StringUtils;
import org.apache.dubbo.common.constants.CommonConstants;
import org.apache.dubbo.common.extension.Activate;
import org.apache.dubbo.rpc.*;

import java.net.InetAddress;

// 必须显式声明 group：@Activate 不写 group 时 Dubbo 不会把它算作激活扩展，两侧都跑才符合本过滤器语义
@Activate(group = {CommonConstants.PROVIDER, CommonConstants.CONSUMER})
public class DubboRequestFilter implements Filter {
	@Override
	public Result invoke(Invoker<?> invoker, Invocation invocation) throws RpcException {
		if (RpcContext.getContext().isConsumerSide()) {
			processOnConsumerSide();
			return invoker.invoke(invocation);
		}
		return invokeOnProviderSide(invoker, invocation);
	}

	private void processOnConsumerSide() {
		RequestContext context = RequestContext.getContext();
		String traceId = context.getTraceId();
		if (StringUtils.isEmpty(traceId)) {
			// HTTP 入口已经生成过 traceId，从 MDC 里取
			traceId = TraceIdUtil.getTraceId();
		}
		if (StringUtils.isEmpty(traceId)) {
			// 非 HTTP 入口（定时任务、MQ 消费、上游 Dubbo 服务）发起调用时两边都没有 traceId，
			// 这里必须自己生成，否则整条下游链路都拿不到 traceId
			traceId = TraceIdUtil.generateTraceId(TraceIdUtil.getTracePre());
		}
		context.setTraceId(traceId);
		if (context.getRequestTime() == null) {
			context.setRequestTime(System.currentTimeMillis());
		}
		if (StringUtils.isEmpty(context.getRequestHostname())) {
			context.setRequestHostname(getCurrentHostname());
		}
		setRpcAttachment("traceId", context.getTraceId());
		setRpcAttachment("trxId", context.getTrxId());
		setRpcAttachment("requestTime", context.getRequestTime());
		setRpcAttachment("requestHostname", context.getRequestHostname());
		setRpcAttachment("requestUserId", context.getRequestUserId());
		setRpcAttachment("requestLanguage", context.getRequestLanguage());
		setRpcAttachment("upstreamTraceLevel", "1");
	}

	private Result invokeOnProviderSide(Invoker<?> invoker, Invocation invocation) {
		processOnProviderSide();
		String traceId = RequestContext.getContext().getTraceId();
		if (StringUtils.isEmpty(traceId)) {
			return invoker.invoke(invocation);
		}
		// 业务代码返回的 Result 与日志都从 MDC 取 traceId，服务端也要补上；
		// Dubbo 线程是复用的，调用结束必须恢复原值，避免污染同一线程上的下一个请求
		String previousTraceId = TraceIdUtil.getTraceId();
		TraceIdUtil.setTraceId(traceId);
		try {
			return invoker.invoke(invocation);
		} finally {
			if (StringUtils.isEmpty(previousTraceId)) {
				TraceIdUtil.remove();
			} else {
				TraceIdUtil.setTraceId(previousTraceId);
			}
		}
	}

	private void processOnProviderSide() {
		// 只认服务端附件：同一线程上可能残留上一次出站调用写下的客户端附件，
		// RpcContext#getAttachment 会优先读客户端附件，串味后 traceId 会张冠李戴
		RpcContextAttachment attachment = RpcContext.getServerAttachment();
		RequestContext context = RequestContext.createContext();
		context.setTraceId(attachment.getAttachment("traceId"));
		context.setTrxId(attachment.getAttachment("trxId"));
		context.setRequestHostname(attachment.getAttachment("requestHostname"));
		context.setRequestUserId(attachment.getAttachment("requestUserId"));
		context.setRequestLanguage(attachment.getAttachment("requestLanguage"));
		context.setRequestTime(getAttachmentAsLong(attachment, "requestTime"));
		context.setUpstreamTraceLevel(getAttachmentAsInteger(attachment, "upstreamTraceLevel"));
	}

	private Long getAttachmentAsLong(RpcContextAttachment attachment, String key) {
		String value = attachment.getAttachment(key);
		if (StringUtils.isBlank(value)) {
			return null;
		}
		try {
			return Long.valueOf(value.trim());
		} catch (NumberFormatException e) {
			// 上游可能是不受控的老客户端或手工调用，传了非法值只丢字段，不能让业务调用失败
			return null;
		}
	}

	private Integer getAttachmentAsInteger(RpcContextAttachment attachment, String key) {
		String value = attachment.getAttachment(key);
		if (StringUtils.isBlank(value)) {
			return null;
		}
		try {
			return Integer.valueOf(value.trim());
		} catch (NumberFormatException e) {
			return null;
		}
	}

	private void setRpcAttachment(String key, Object value) {
		if (value == null) {
			return;
		}
		String valueString = value.toString();
		if (StringUtils.isEmpty(valueString)) {
			return;
		}
		RpcContext.getContext().setAttachment(key, valueString);
	}

	private String getCurrentHostname() {
		try {
			return InetAddress.getLocalHost().getHostName();
		} catch (Exception e) {
			return "";
		}
	}
}
