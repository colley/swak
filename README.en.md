
<h1 align="center" style="margin: 30px 0 30px; font-weight: bold;">SWAK v3.0.0</h1>
<h4 align="center">A multi-component Java rapid development framework built on Spring Boot 4</h4>
<p align="center">
	<a href="https://search.maven.org/search?q=g:io.gitee.mcolley%20a:swak*"><img src="https://img.shields.io/maven-central/v/io.gitee.mcolley/swak-core.svg"></a>
	<a href="https://github.com/colley/swak/blob/main/LICENSE"><img src="https://img.shields.io/github/license/mashape/apistatus.svg"></a>
</p>
<p align="center"><a href="README.md">简体中文</a> | <b>English</b></p>

## Overview

SWAK is a microservice framework built on Spring Boot 4 (JDK 17), bundling common infrastructure and business modules so an application can be built and deployed quickly. It provides unified request/response contracts and conventions, multi-environment and multi-datacenter support, extension points for multiple businesses and scenarios, fault tolerance, rate limiting, isolation and fallback, plus API and business monitoring. Common utilities, whitelisting and dry-run capabilities are included.

SWAK consists of three parts: the SWAK architecture, SWAK components, and the SWAK archetypes.

Documentation: https://colley.github.io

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

### Runtime and Dependency Versions

Name | Version | Notes
------ |--------| ----
`JDK` | 17 | JDK 17+ required for both compile and runtime
`spring boot` | 4.1.1 | Base framework
`spring cloud` | 2025.1.5 | Microservice components
`spring cloud alibaba` | 2025.1.0.0 | Nacos and others
`mybatis` | 3.5.19 | mybatis-spring 4.1.0
`jackson` | 3.1.5 | `tools.jackson.*` namespace
`dubbo` | 3.3.7 | Core artifacts are `provided`, add them in your application
`redisson` | 4.8.0 | Distributed cache / delayed queue

> Compile with JDK 17, for example:
> ``` bash
> export JAVA_HOME=/path/to/jdk-17
> ./mvnw clean install -DskipTests
> ```

### Quick Start

Adding the starter is all it takes to boot — no extra configuration. The auto-configuration entry point is `com.swak.autoconfigure.spring.configuration.SwakAutoConfiguration`:

``` java
@SpringBootApplication
public class Application {

    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

Controllers return `Response<T>`; exceptions are translated into the standard response by the framework's global handler:

``` java
@RestController
@RequestMapping("/order")
public class OrderController {

    @GetMapping("/{id}")
    public Response<Order> detail(@PathVariable Long id) {
        // A failed assertion throws ArgumentException with PARAM_MISS(1001)
        SwakAssert.notNull(id, "id must not be null");
        return Response.success(orderService.get(id));
    }
}
```

Verify the wiring with the built-in endpoints: `GET /healthCheck`, `GET /monitor/runtime`, `GET /dictionary/localDict?category=xxx`.

> **`SystemEnvironmentConfigurable` must be registered by the application** — it is not an auto-configured bean. Without it the local enum dictionary is never registered (only a warning is logged) and the scheduler from `swak-job-boot-starter` is not assembled either. Most projects declare it in the application class:
>
> ``` java
> @Bean
> public SystemEnvironmentConfigurable swakEnvironment() {
>     SystemEnvironmentConfigurable env = new SystemEnvironmentConfigurable();
>     env.setBasePackage("com.example");    // root package scanned for enums
>     env.setInitializeLocalType(true);     // enable local enum registration
>     return env;
> }
> ```

For the full auto-configuration list, extension points, async thread pool, i18n and every optional component, see [`swak-spring-boot-starter/README.md`](swak-spring-boot-starter/README.md).

### Modules

Module | Description
------ | ----
`swak-common` | Utilities, unified response, error codes, exception hierarchy, i18n support
`swak-core` | Core capabilities: command, monitoring, cache abstraction, extension points
`swak-i18n` | i18n resources and message resolution (`ResultMessages`, `ValidationMessages`)
`swak-mybatis` | MyBatis enhancements: condition builder, dynamic SQL, pagination
`swak-dubbo` | Dubbo filters, context and trace propagation
`swak-formula` | Groovy formula engine
`swak-spring-boot-starter` | Auto-configuration entry point
`swak-license` | License capabilities (core / spi / boot-starter)
`components` | Optional components, see “SWAK Components” below
`swak-bom` | Unified dependency version management
`swak-test-runner` | Aggregated tests and coverage across all modules

### Error Codes

Every framework error code implements `com.swak.common.enums.IResultCode`, with `com.swak.common.enums.BasicErrCode` as the built-in implementation. Codes are grouped by segment: `0` success, `4xx` HTTP client errors, `5xx` server errors, `6xx` security and throttling, `999` framework fallback, `1000~1099` parameter validation, `1100~1199` Excel, `1200~1299` Formula, `2000~2099` business fallback.

``` java
// success
Response<User> ok = Response.success(user);

// failure: without a code it falls back to 500, otherwise the given code/msg is returned as-is
Response<Void> fail = Response.fail(BasicErrCode.PARAM_MISS);
Result<Void> fail2 = Result.fail(BasicErrCode.DATA_EXISTED);
```

The full code table, the i18n key rule, the exception-to-code mapping and a custom error code template are maintained once in the Chinese [README.md](README.md#通用-errorcode).

### SWAK Archetypes

Two Maven archetypes are provided, see [SWAK archetype](https://colley.github.io/#/archetype) for details.

### SWAK Components

We also provide a set of general-purpose components that speed up development.

Component | Description
------ | ----
`swak-excel-boot-starter` | Excel/CSV import and export, row-level validation with error location
`swak-datarchiver-boot-starter` | Data archiving (MySQL / ClickHouse)
`swak-job-boot-starter` | Scheduled jobs (Quartz) and distributed scheduling
`swak-operatelog-boot-starter` | Operation log collection
`swak-extcache-boot-starter` | Multi-level cache (Caffeine + Redis), delayed queue
`swak-distributed-lock-boot-starter` | Distributed lock and the `@Lockable` annotation

Detailed component documentation lives under the [`Swak components` directory](https://colley.github.io/#/components/swak-extension).

### License

[Apache License 2.0](https://github.com/colley/swak/blob/main/LICENSE)
