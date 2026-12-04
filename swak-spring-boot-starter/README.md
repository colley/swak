# SWAK Spring Boot Starter 使用说明

> 版本 v3.0.0 · JDK 17 · Spring Boot 4.1.1

## 一、模块定位

`swak-spring-boot-starter` 是 SWAK 的自动装配入口，聚合 `swak-common`、`swak-core`、`swak-i18n`，并依赖 `spring-boot-starter-webmvc`。引入后即可获得：

- 统一响应 `Response<T>` / `Result<T>` 与全局错误码 `BasicErrCode`
- 国际化（`ResultMessages` / `DictMessages`）与 `Lang` 语言参数解析
- `EnumType` 枚举体系、`@EnumValid` 校验、本地枚举字典
- 多场景扩展点（`ExtensionPoint` + `@Extension` + `ExtensionExecutor`）
- 异步线程池、事件总线线程池与线程池监控
- 内置健康检查、JVM 监控、字典查询端点
- `@EnableWebMvc`、`@EnableAspectJAutoProxy` 与 `SwakMvcConfigurer` 委派

## 二、快速开始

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
 </dependency>
```

启动类无需额外注解，`SwakAutoConfiguration` 会扫描 `com.swak` 包并装配内置组件：

``` java
@SpringBootApplication
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

### 运行环境

名称 | 版本 | 备注
------ | ---- | ----
`JDK` | 17 | 编译与运行均要求 JDK 17+
`spring boot` | 4.1.1 | 基础框架
`spring cloud` | 2025.1.5 | 微服务组件
`spring cloud alibaba` | 2025.1.0.0 | Nacos 等
`jackson` | 3.1.5 | `tools.jackson.*` 命名空间

## 三、自动配置清单

`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 注册了 4 个配置类：

配置类 | 职责 | 生效条件
------ | ---- | ----
`SwakAutoConfiguration` | 组件扫描、国际化、拦截器、字典服务、线程池监控 | 默认启用
`AsyncThreadPoolConfiguration` | 创建 `swakAsyncTaskExecutor` 与 `SwakAsyncConfigurer` | 容器中存在 `AsyncConfigProperties` Bean
`SwakExtensionAutoConfiguration` | `ExtensionRepository` / `ExtensionFinder` / `ExtensionExecutor` | 默认启用
`SwakDelegatingMvcConfiguration` | 把 `SwakMvcConfigurer` 委派给 Spring MVC | 默认启用

关键 Bean：

Bean | 说明
------ | ----
`SpringBeanFactory` | 静态获取 Bean 的入口，供非 Spring 管理的类使用
`LocalDictionaryService` | 本地枚举字典查询（可自定义覆盖）
`SwakCompositeInterceptor` | 汇总所有 `SwakInterceptor`，按 `priority()` 排序执行
`SwakHttpInterceptor` | 生成/透传 `traceId`，写入 `RequestContext`（userId、appCode、trxId）
`swakLocaleResolver` | `LocaleCompositeResolver`，默认读取请求参数 `Lang`
`swakI18nMessageSource` / `messageI18nSource` | 错误码国际化，装配后 `I18nMessageUtil` 即可直接使用
`i18nDictMessageSource` / `messageI18nDictSource` | 枚举字典国际化，装配后 `I18nDict` 即可直接使用
`asyncThreadPoolMonitor` | 线程池监控，采样周期 180s

> `SwakAutoConfiguration` 使用 `@ComponentScan("com.swak")`，因此框架包内的 Controller、Handler、Aware 会被一并注册；业务包若也在 `com.swak` 下会被同时扫描到，建议业务使用独立根包。

### 3.1 系统环境配置（可选 Bean）

`SystemEnvironmentConfigurable` 不会自动创建，需要应用自行注册。注册后可解锁本地枚举字典、任务调度环境后缀、`traceId` 前缀、自定义国际化资源等能力：

``` java
@Bean
public SystemEnvironmentConfigurable systemEnvironmentConfigurable() {
    // 参数：扫描包 + 是否注册本地枚举
    SystemEnvironmentConfigurable config = new SystemEnvironmentConfigurable("com.example", true);
    config.setDefaultLocale(Locale.SIMPLIFIED_CHINESE);
    config.setLocaleParamName("Lang");
    config.setI18nBaseNames("i18n/OrderMessages");
    config.setSystemAppCode("demo-app");
    config.setTraceIdPre("demo");
    return config;
}
```

能力 | 依赖的属性
------ | ----
本地枚举字典 | `initializeLocalType=true` 且 `basePackages` 非空
额外错误码资源 | `i18nBaseNames`；字典资源用 `i18nDictNames`
默认语言 / 语言参数名 | `defaultLocale` / `localeParamName`
链路标识 | `traceIdPre` / `systemAppCode` / `headerUserKey`（默认 `userId`）
任务调度应用名 | `appName` + `spring.profiles.active`（local 环境自动加环境后缀）

## 四、内置端点

路径 | 方法 | 说明
------ | ---- | ----
`/healthCheck?debug=true` | GET | 健康检查，返回 `pong`；`debug=true` 时打印全部请求头
`/monitor/memory` | GET | 堆/非堆内存概览
`/monitor/memoryPool` | GET | 内存分代（MemoryPool）明细
`/monitor/threads` | GET | 线程列表与状态
`/monitor/runtime` | GET | JVM 运行时信息
`/monitor/garbage` | GET | GC 统计
`/monitor/classloading` | GET | 类加载统计
`/monitor/niobuffer` | GET | NIO Buffer 池
`/dictionary/localDict?category=OrderStatus&relation=xxx` | GET | 按枚举类型查询本地字典，`relation` 指定分类字典名（用于回填分类名称）
`/dictionary/localDict/batch?category=a,b` | POST | 批量查询多个枚举类型

## 五、统一响应与错误码

错误码契约（`IResultCode`）、段位分配、`BasicErrCode` 完整码表、i18n key 规则与自定义错误码模板统一维护在[根目录 README 的「通用 ErrorCode」](../README.md#通用-errorcode)，本节只写 starter 在 Controller 与异常侧的使用方式。

### 5.1 Response / Result

`Result<T>` 实现 `Response<T>`，固定字段为 `code`、`msg`、`data`、`success`、`timestamp`、`traceId`，`isSuccess()` 的判断口径是 `code == 0`。Controller 返回值推荐直接用接口类型 `Response<T>`。

``` java
// 成功
Response<User> ok = Response.success(user);
Result<Void> ok2 = Result.success();

// 失败：不传错误码时走 500，传入错误码则透传对应的 code/msg
Response<Void> fail = Response.fail(BasicErrCode.PARAM_MISS);
Result<Void> fail2 = Result.fail(BasicErrCode.DATA_EXISTED);
```

### 5.2 异常与断言

异常 | 默认错误码
------ | ----
`SwakException` | `SWAK_ERROR(999)`，未预期异常
`BizException` | `BIZ_ERROR(2000)`，可预期业务异常
`ArgumentException` | `PARAM_INVALID(1000)`；`SwakAssert` 断言用 `PARAM_MISS(1001)`
`ExcelException` | 无默认码，构造时传入 `ExcelErrCode`
`DistributedLockException` | 无默认码，构造时显式传入错误码

``` java
SwakAssert.notNull(orderId, "orderId 不能为空");          // -> PARAM_MISS(1001)
throw new BizException(BasicErrCode.DATA_STATUS_ERROR);   // -> 2006
```

业务自定义错误码按段位新增 `IResultCode` 枚举即可（例如订单用 `2100~2199`），枚举模板与国际化示例见根 README。

## 六、枚举与本地字典

枚举实现 `EnumType`，即可参与 `@EnumValid` 校验、本地字典下发与国际化：

``` java
public enum OrderStatus implements EnumType {
    CREATED("10", "已创建"),
    PAID("20", "已支付");

    private final String value;
    private final String name;

    OrderStatus(String value, String name) {
        this.value = value;
        this.name = name;
    }

    @Override
    public String getValue() { return value; }

    @Override
    public String getName() { return name; }

    @Override
    public String category() { return "ORDER_STATUS"; }
}
```

``` java
public class OrderQuery {
    @EnumValid(value = OrderStatus.class, notEmpty = true)
    private String status;
}
```

启动时 `LocalEnumTypeInitializedAware` 会把实现 `EnumType` 的枚举注册进本地仓库，前提是已注册 `SystemEnvironmentConfigurable` 且开启 `initializeLocalType`（否则仅打印告警，不注册）。之后可直接下发前端：

``` bash
GET /dictionary/localDict?category=OrderStatus
```

返回 `value` / `name` / `category` / `sortOrder` 列表，`isHidden() = true` 的项会被过滤。

## 七、多场景扩展点

扩展点用于“同一接口在不同业务场景下有不同实现”：

``` java
public interface PriceCalculator extends ExtensionPoint {
    BigDecimal calc(Long skuId);
}
```

``` java
@Extension(bizId = "mall", useCase = "price", scenario = "vip")
public class VipPriceCalculator implements PriceCalculator {
    @Override
    public BigDecimal calc(Long skuId) {
        // VIP 价格逻辑
        return BigDecimal.ZERO;
    }
}
```

``` java
@Autowired
private ExtensionExecutor extensionExecutor;

BizScenario scenario = BizScenario.valueOf("mall", "price", "vip");
BigDecimal price = extensionExecutor.execute(PriceCalculator.class, scenario,
        calculator -> calculator.calc(skuId));
```

- `bizId`、`useCase`、`scenario` 分别对应业务、用例、场景，未指定时使用默认占位符
- 无返回值场景用 `extensionExecutor.executeVoid(...)`
- 扩展实现以 `@Component` 注册（`@Extension` 已包含）

## 八、异步、线程池与事件总线

容器中存在 `AsyncConfigProperties` Bean 时，自动创建名为 `swakAsyncTaskExecutor` 的线程池，并将其注册为 `@Async` 默认执行器：

``` java
@Configuration
public class AsyncConfig {

    @Bean
    public AsyncConfigProperties asyncConfigProperties() {
        AsyncProperties properties = new AsyncProperties();
        properties.setCorePoolSize(8);
        properties.setMaxPoolSize(32);
        properties.setQueueCapacity(1000);
        return properties;
    }
}
```

``` java
@Async
public void sendMail(String to) {
    // 由 swakAsyncTaskExecutor 执行
}
```

默认值：核心线程 2、最大线程 15、队列 600；拒绝策略 `AbortPolicy`，停机时等待任务完成（60s）。异步未捕获异常由 `SwakAsyncConfigurer` 统一记录。

事件总线：定义 `EventBusConfig` Bean 后自动创建 `EventHandlerAdapter`（独立线程池，默认丢弃最旧任务），并纳入线程池监控。

## 九、国际化

默认加载两组资源：

资源基名 | 用途
------ | ----
`i18n/ResultMessages` | 错误码消息（`BasicErrCode`、业务错误码）
`i18n/DictMessages` | 枚举字典名称（`EnumType#getName`）

语言解析顺序由 `LocaleCompositeResolver` 决定，默认读取请求参数 `Lang`（如 `?Lang=zh_CN`），未指定时使用请求头或系统默认 Locale。

自定义方式：

1. `spring.messages.basename` 追加业务资源（默认的 `i18n/ResultMessages`、`i18n/DictMessages` 会自动合并，无需重复声明）
2. 注册 `SystemEnvironmentConfigurable` Bean 可定制扫描包、默认 Locale、`Lang` 参数名、额外资源名、`traceId` 前缀等

``` properties
spring.messages.basename=i18n/OrderMessages
```

## 十、可选组件

按需引入，均为独立 starter，不与核心框架耦合：

组件 | 说明
------ | ----
`swak-excel-boot-starter` | Excel/CSV 导入导出（封装 EasyExcel），统一表头与行级校验
`swak-job-boot-starter` | 嵌入式任务调度（数据库锁，支持分布式/分片/开关）
`swak-extcache-boot-starter` | 多级缓存（Caffeine + Redis）与延迟队列
`swak-distributed-lock-boot-starter` | 分布式锁与 `@Lockable`
`swak-datarchiver-boot-starter` | 数据归档（MySQL / ClickHouse）
`swak-operatelog-boot-starter` | 操作日志采集

### Excel

``` java
// 导出
ExcelWriteHandler.write(response.getOutputStream(), UserExcel.class)
        .writeExcelParams(new WriteExcelParams())
        .doWrite(ExcelWriteData.newWriteData(rows, UserExcel.class));

// 导入（含业务校验）
List<UserExcel> rows = ExcelReadHandler.<UserExcel>read(multipartFile)
        .head(UserExcel.class)
        .readExcelParams(new ReadExcelParams())
        .addBizValidator(dataList -> ValidationResult.success())
        .doRead(list -> list);
```

### 任务调度

``` java
@Slf4j
@SwakScheduled(cron = "0/5 * * * * ?", distributed = true, enabled = "${swak.job.hello.enabled:true}")
public class HelloJob implements EasyJobHandler {

    @Override
    public Response<Void> execute(EasyJobContext context) {
        log.info("hello job, shard={}/{}", context.getShardingNum(), context.getShardingCount());
        return Response.success();
    }
}
```

``` java
@Bean
public EasyJobConfig easyJobConfig(JdbcTemplate jdbcTemplate) {
    EasyJobConfig config = new EasyJobConfig();
    config.setJdbcTemplate(jdbcTemplate);
    config.setAppName("demo-app");
    return config;
}
```

调度表需提前创建（表名可通过 `EasyJobConfig` 修改）。另外 `EasyJobAutoConfiguration` 依赖 `SystemEnvironmentConfigurable` Bean 读取应用名与环境后缀，未注册时任务调度不会装配：

``` sql
CREATE TABLE `easy_job_info` (
     `id` bigint(20) NOT NULL AUTO_INCREMENT COMMENT '主键ID',
     `app_name` varchar(50) DEFAULT NULL COMMENT '应用名称',
     `job_name` varchar(80) NOT NULL COMMENT 'job名称',
     `schedule_type` varchar(80) NOT NULL COMMENT '调度类型',
     `schedule_conf` varchar(128) NOT NULL COMMENT '调度配置',
     `executor_handler` varchar(255) NOT NULL COMMENT '执行器任务handler',
     `sharding_num` int(11) DEFAULT NULL COMMENT '分片序号',
     `sharding_count` int(11) DEFAULT NULL COMMENT '分片数',
     `schedule_enabled` varchar(255) DEFAULT NULL COMMENT '开关配置，支持配置中心配置',
     `executor_param` varchar(512) DEFAULT NULL COMMENT '执行器任务参数',
     `trigger_last_time` bigint(13) NOT NULL COMMENT '上次调度时间',
     `trigger_next_time` bigint(13) NOT NULL COMMENT '下次调度时间',
     PRIMARY KEY (`id`) USING BTREE,
     UNIQUE KEY `uniq_job_appname` (`job_name`,`app_name`) USING BTREE
) ENGINE=InnoDB AUTO_INCREMENT=1 DEFAULT CHARSET=utf8 COMMENT='EasyJob信息表';

CREATE TABLE `easy_job_lock` (
     `app_name` varchar(50) NOT NULL COMMENT '应用名称',
     `lock_name` varchar(50) NOT NULL COMMENT '锁名称',
     PRIMARY KEY (`lock_name`,`app_name`) USING BTREE
) ENGINE=InnoDB DEFAULT CHARSET=utf8 COMMENT='job锁表';
```

### 缓存与分布式锁

``` java
@ExtCacheable(cacheNames = "user", key = "#id", expireTime = 60, timeUnit = TimeUnit.SECONDS, multiLevel = true)
public User loadUser(Long id) {
    return userMapper.selectById(id);
}

@Lockable(key = "#orderId", timeToTry = 1000, leaseTime = 5000, timeUnit = TimeUnit.MILLISECONDS)
public void submit(Long orderId) {
    // 重复提交保护
}
```

## 十一、其它能力

- `SwakRestTemplate`：统一 HTTP 客户端封装，底层使用 JDK `HttpClient`（不再依赖 httpclient5）
- `SwakMvcConfigurer`：实现该接口即可参与 MVC 配置，由 `SwakDelegatingMvcConfiguration` 统一委派
- 监控：`/monitor/*` 端点 + `AsyncThreadPoolMonitor` 线程池指标
- 事件总线：`EventBusListener` / `EventHandler` + `EventHandlerAdapter`
- JWT：`JwtTokenUtils`、`SwakAuthenticationFilter`、`SecurityUtils`
- ID 生成：`IdGeneratorFactory` / `MysqlIdGeneratorFactory`（基于号段表 `id_segment.sql`）

## 十二、构建

``` bash
export JAVA_HOME=/path/to/jdk-17
./mvnw -pl swak-spring-boot-starter -am clean install -DskipTests
```

覆盖率门禁（全仓）：

``` bash
./mvnw clean verify -Pcoverage-gate -Dcoverage.minimum=0.30
```
