
<h1 align="center" style="margin: 30px 0 30px; font-weight: bold;">SWAK v3.0.0</h1>
<h4 align="center">基于 Spring Boot 4 多组件集成的 Java 快速开发框架</h4>
<p align="center">
	<a href="https://search.maven.org/search?q=g:io.gitee.mcolley%20a:swak*"><img src="https://img.shields.io/maven-central/v/io.gitee.mcolley/swak-core.svg"></a>
	<a href="https://github.com/colley/swak/blob/main/LICENSE"><img src="https://img.shields.io/github/license/mashape/apistatus.svg"></a>
</p>
<p align="center"><b>简体中文</b> | <a href="README.en.md">English</a></p>

## 简介

SWAK 基于 Spring Boot 4 构建微服务架构，集成通用的基础技术模块和业务模块，可快速搭建直接部署的应用。框架提供统一的接口出入参与公共规范，支持多环境多机房、多业务多场景扩展点，支持容错、限流、隔离、兜底，支持接口与业务监控。内置通用工具类，并支持白名单、穿越预演能力。

SWAK 分为三个部分：SWAK 架构、SWAK 组件以及 SWAK 脚手架。

文档地址：https://colley.github.io

### Latest Version: [![Maven Central](https://img.shields.io/maven-central/v/io.gitee.mcolley/swak-core.svg)](https://search.maven.org/search?q=g:io.gitee.mcolley%20a:swak*)

``` xml
 <dependency>
    <groupId>io.gitee.mcolley</groupId>
    <artifactId>swak-bom</artifactId>
    <version>Latest Version</version>
    <type>pom</type>
    <scope>import</scope>
 </dependency>
 <dependency>
    <groupId>io.gitee.mcolley</groupId>
     <artifactId>swak-spring-boot-starter</artifactId>
     <version>Latest Version</version>
 </dependency>

```

### 运行环境与依赖版本

名称 | 版本 | 备注
------ |--------| ----
`JDK` | 17 | 编译与运行均要求 JDK 17+
`spring boot` | 4.1.1 | 基础框架
`spring cloud` | 2025.1.5 | 微服务组件
`spring cloud alibaba` | 2025.1.0.0 | Nacos 等
`mybatis` | 3.5.19 | mybatis-spring 4.1.0
`jackson` | 3.1.5 | `tools.jackson.*` 命名空间
`dubbo` | 3.3.7 | 核心包 `provided`，由使用方引入
`redisson` | 4.8.0 | 分布式缓存/延迟队列

> 编译需指定 JDK 17，例如：
> ``` bash
> export JAVA_HOME=/path/to/jdk-17
> ./mvnw clean install -DskipTests
> ```

### 快速开始

引入 starter 后无需额外配置即可启动，自动装配入口为 `com.swak.autoconfigure.spring.configuration.SwakAutoConfiguration`：

``` java
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

Controller 统一返回 `Response<T>`，异常交给框架的全局处理器转成标准响应：

``` java
@RestController
@RequestMapping("/order")
public class OrderController {

    @GetMapping("/{id}")
    public Response<Order> detail(@PathVariable Long id) {
        // 断言失败抛 ArgumentException，错误码 PARAM_MISS(1001)
        SwakAssert.notNull(id, "id 不能为空");
        return Response.success(orderService.get(id));
    }
}
```

启动后用内置端点确认装配结果：`GET /healthCheck`、`GET /monitor/runtime`、`GET /dictionary/localDict?category=xxx`。

> **`SystemEnvironmentConfigurable` 需要应用自己注册**，它不是自动 Bean。缺少它时本地枚举字典不会注册（只打 warn），`swak-job-boot-starter` 的调度器也不会装配。通常在启动类里声明即可：
>
> ``` java
> @Bean
> public SystemEnvironmentConfigurable swakEnvironment() {
>     SystemEnvironmentConfigurable env = new SystemEnvironmentConfigurable();
>     env.setBasePackage("com.example");    // 枚举扫描根包
>     env.setInitializeLocalType(true);     // 打开本地枚举注册
>     return env;
> }
> ```

自动配置清单、扩展点、异步线程池、国际化与各组件的完整用法见 [`swak-spring-boot-starter/README.md`](swak-spring-boot-starter/README.md)。

### 模块说明

模块 | 说明
------ | ----
`swak-common` | 通用工具、统一响应、错误码、异常体系、国际化支撑
`swak-core` | 核心能力：命令、监控、缓存抽象、扩展点等
`swak-i18n` | 国际化资源与消息解析（含 `ResultMessages`、`ValidationMessages`）
`swak-mybatis` | MyBatis 增强：条件构造器、动态 SQL、分页
`swak-dubbo` | Dubbo 过滤器、上下文与链路透传
`swak-formula` | Groovy 公式引擎
`swak-spring-boot-starter` | 自动装配入口
`swak-license` | 授权能力（core / spi / boot-starter）
`components` | 可选组件，见下方“SWAK Components”
`swak-bom` | 依赖版本统一管理
`swak-test-runner` | 全模块聚合测试与覆盖率统计

### 通用 ErrorCode

框架内置错误码统一实现 `com.swak.common.enums.IResultCode`（通用 `BasicErrCode`、组件 `ExcelErrCode` / `FormulaResultCode`），业务方按同一接口扩展即可。错误码由**通用段位**与**业务私有段位**组成，既保证跨应用语义一致，也允许各业务线按段位扩展。

`IResultCode` 只约定两件事：

``` java
public interface IResultCode extends I18nCode {
    Integer getCode();
    String getMsg();
    // 默认方法：getI18nMsg(Object... args)、eq(String/Integer)、fallback()、getAlias()
}
```

#### 段位分配

段位 | 用途 | 说明
------ | ---- | ----
`0` | 成功 | 仅 `SUCCESS(0)`
`4xx` | HTTP 客户端错误 | 与 HTTP 标准语义对齐（400/401/403/404/405/413/415）
`5xx` | 服务端异常 | 500/502/503/504，需触发运维告警
`6xx` | 安全与流量控制 | 签名、重复提交、限流、IP 黑名单、授权
`999` | 框架兜底异常 | 未预期异常的统一出口
`1000~1099` | 通用参数校验 | 与 JSR 303 校验结果对应
`1100~1199` | Excel 组件 | `ExcelErrCode`
`1200~1299` | Formula 组件 | `FormulaResultCode`
`2000~2099` | 通用业务兜底 | 无专属模块时的 CRUD/数据状态兜底

#### 通用错误码一览（BasicErrCode）

常量 | Code | 默认消息
------ | ---- | ----
`SUCCESS` | 0 | 操作成功
`SWAK_ERROR` | 999 | 系统繁忙，请稍后再试
`BAD_REQUEST` | 400 | 请求参数格式错误
`UNAUTHORIZED` | 401 | 未登录或登录已过期，请先登录
`FORBIDDEN` | 403 | 无权限访问该资源
`NOT_FOUND` | 404 | 请求的资源或接口不存在
`METHOD_NOT_ALLOWED` | 405 | 请求方法不被允许
`PAYLOAD_TOO_LARGE` | 413 | 请求数据量过大，请减小请求体大小
`UNSUPPORTED_MEDIA_TYPE` | 415 | 不支持的媒体类型
`INTERNAL_ERROR` | 500 | 服务器内部异常，请稍后再试
`BAD_GATEWAY` | 502 | 网关错误，依赖的下游服务异常
`SERVICE_UNAVAILABLE` | 503 | 服务暂不可用，请稍后再试
`GATEWAY_TIMEOUT` | 504 | 网关超时，下游服务响应过慢
`SIGN_ERROR` | 600 | 接口签名校验失败
`REPEAT_SUBMIT` | 601 | 请勿重复提交，请稍后再试
`RATE_LIMITED` | 602 | 操作过于频繁，已被限流，请稍后再试
`IP_FORBIDDEN` | 604 | 当前访问IP已被列入黑名单
`LICENSE_EXPIRED` | 605 | 系统授权已失效，请联系管理员获取授权
`PARAM_INVALID` | 1000 | 参数不合法
`PARAM_MISS` | 1001 | 必填参数不能为空
`PARAM_TYPE_ERROR` | 1002 | 参数类型错误
`PARAM_FORMAT_ERROR` | 1003 | 参数格式不正确
`PARAM_OUT_OF_RANGE` | 1004 | 参数值超出允许范围
`PARAM_ILLEGAL_CHAR` | 1005 | 参数包含非法字符
`BIZ_ERROR` | 2000 | 业务处理异常，请稍后再试
`SAVE_FAILED` | 2001 | 数据保存失败
`UPDATE_FAILED` | 2002 | 数据更新失败
`DELETE_FAILED` | 2003 | 数据删除失败
`QUERY_FAILED` | 2004 | 数据查询失败
`DATA_CONFLICT` | 2005 | 数据已发生变更，请刷新后重试
`DATA_STATUS_ERROR` | 2006 | 当前数据状态不允许此操作
`DATA_EXISTED` | 2007 | 数据已存在，请勿重复操作

#### 统一响应体

`com.swak.common.dto.Result<T>` 实现 `Response<T>`，固定字段为 `code`、`msg`、`data`、`success`、`timestamp`、`traceId`；`isSuccess()` 的判断口径是 `code == 0`。

``` java
// 成功
Result<User> ok = Result.success(user);
Result<Void> ok2 = Result.success();

// 失败
Result<Void> fail = Result.fail();                                  // 500 系统内部异常
Result<Void> fail2 = Result.fail(BasicErrCode.DATA_EXISTED);        // 指定错误码
// 带占位参数（以 Excel 组件错误码为例），i18n 消息模板为 “[{0}] 第{1}行数据“{2}”有误”
Result<Void> fail3 = Result.failFormat(ExcelErrCode.DATA_ROW_ERROR, "用户导入", 12, "手机号格式错误");

// 接口类型（推荐在 Controller 返回值上使用）
Response<Order> resp = Response.success(order);
Response<Order> resp2 = Response.fail(BasicErrCode.DATA_EXISTED);
```

#### 国际化

错误码消息支持国际化，消息 key 规则为 **`枚举全限定名.枚举常量`**，资源文件位于 `swak-i18n` 的 `i18n/ResultMessages*.properties`：

``` properties
# i18n/ResultMessages_zh_CN.properties
com.swak.common.enums.BasicErrCode.SUCCESS=操作成功
com.swak.common.enums.BasicErrCode.DATA_EXISTED=数据已存在，请勿重复操作
```

默认消息写在枚举构造参数里，作为找不到资源时的兜底；带参数的场景走 `MessageFormat` 占位符：

``` java
// i18n 消息模板：[{0}] 第{1}行数据“{2}”有误
String msg = ExcelErrCode.DATA_ROW_ERROR.getI18nMsg("用户导入", 12, "手机号格式错误");
// => [用户导入] 第12行数据“手机号格式错误”有误
```

> 使用前需确保 `MessageSource` 已由 `swak-spring-boot-starter` 装配；未装配时 `getI18nMsg` 会退化为枚举内置的默认消息。

#### 异常与错误码

所有框架异常继承 `com.swak.common.exception.core.BaseException`，通过 `getErrCode()` / `getErrMessage()` 携带错误码，可直接转成 `Result`。

异常 | 默认错误码
------ | ----
`SwakException` | `SWAK_ERROR(999)`，未预期的系统异常
`BizException` | `BIZ_ERROR(2000)`，可预期的业务异常（无需重试）
`ArgumentException` | `PARAM_INVALID(1000)`，参数校验失败
`ExcelException` | 无默认码，构造时传入 `ExcelErrCode`
`DistributedLockException` | 无默认码，构造时显式传入错误码

``` java
// 业务异常：指定错误码
throw new BizException(BasicErrCode.DATA_STATUS_ERROR);

// 业务异常：自定义消息，错误码仍为 2000
throw new BizException("订单已关闭，无法发货");

// 断言：失败抛 ArgumentException，默认错误码 1000；
// notNull/notEmpty/notBlank 等断言使用 PARAM_MISS(1001)
SwakAssert.notNull(orderId, "orderId 不能为空");
SwakAssert.state(amount.signum() > 0, BasicErrCode.PARAM_OUT_OF_RANGE, amount);
```

#### 自定义业务错误码

业务模块按段位新增枚举即可，实现 `IResultCode` 后可直接用于 `Result.fail(...)`、`BizException` 与国际化：

``` java
public enum OrderErrCode implements IResultCode {
    ORDER_NOT_FOUND(2101, "订单不存在"),
    ORDER_CLOSED(2102, "订单已关闭，无法操作");

    private final Integer code;
    private final String msg;

    OrderErrCode(Integer code, String msg) {
        this.code = code;
        this.msg = msg;
    }

    @Override
    public Integer getCode() { return code; }

    @Override
    public String getMsg() { return msg; }
}
```

对应国际化 key 为 `com.example.order.OrderErrCode.ORDER_NOT_FOUND`。建议沿用统一段位：`2100~2199` 订单、`2200~2299` 支付……避免与通用段位（0/4xx/5xx/6xx/999/1000~1299/2000~2007）冲突。

#### 组件专属错误码

组件 | 段位 | 枚举
------ | ---- | ----
Excel 导入导出 | `1101~1108` | `com.swak.excel.enums.ExcelErrCode`（如 `EXCEL_INVALID_TYPE(1107)`、`DATA_ROW_COL_SHEET_ERROR(1104)`）
Formula 公式引擎 | `1200~1201` | `com.swak.formula.common.FormulaResultCode`（`FORMULA_RUN_ERR`、`FORMULA_COMPILE_ERR`）

### SWAK脚手架
我们提供了两个 `archetype`，[SWAK脚手架使用](https://colley.github.io/#/archetype) 点击了解详情。

### SWAK Components
此外，我们还提供了一些非常有用的通用组件，这些组件可以帮助我们提升研发效率。

组件 | 说明
------ | ----
`swak-excel-boot-starter` | Excel/CSV 导入导出、行级校验与错误定位
`swak-datarchiver-boot-starter` | 数据归档（MySQL / ClickHouse）
`swak-job-boot-starter` | 定时任务（Quartz）与分布式调度
`swak-operatelog-boot-starter` | 操作日志采集
`swak-extcache-boot-starter` | 多级缓存（Caffeine + Redis）、延迟队列
`swak-distributed-lock-boot-starter` | 分布式锁与 `@Lockable` 注解

组件详细文档收拢在 [`Swak components` 目录](https://colley.github.io/#/components/swak-extension) 下。

### License

[Apache License 2.0](https://github.com/colley/swak/blob/main/LICENSE)
