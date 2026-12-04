
<h1 align="center" style="margin: 30px 0 30px; font-weight: bold;">Swak v3.0.0</h1>
<h4 align="center">基于SpringBoot多组件集成的Java快速开发框架</h4>
<p align="center">
	<a href="https://search.maven.org/search?q=g:io.gitee.mcolley%20a:swak*"><img src="https://img.shields.io/maven-central/v/io.gitee.mcolley/swak-core.svg"></a>
	<a href="https://github.com/colley/swak/blob/main/LICENSE"><img src="https://img.shields.io/github/license/mashape/apistatus.svg"></a>
</p>

## 简介

SWAK is a microservice framework built on Spring Boot 4 (JDK 17), bundling common infrastructure and business modules so an application can be built and deployed quickly. It provides unified request/response contracts and conventions, multi-environment and multi-datacenter support, extension points for multiple businesses and scenarios, fault tolerance, rate limiting, isolation and fallback, plus API and business monitoring. Common utilities, whitelisting and dry-run capabilities are included.

Error codes are documented in the Chinese [README.md](README.md); the unified codes are defined by `com.swak.common.enums.BasicErrCode` and implement `com.swak.common.enums.IResultCode`.

SWAK分为三个部分，SWAK架构、SWAK组件以及SWAK脚手架。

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

### 依赖中间件版本

中间件名称 | 版本     |备注
------ |--------| ----
`spring boot`  | 4.1.1	 | spring boot


### SWAK脚手架
我们提供了两个`archetype`，[SWAK脚手架使用](https://colley.github.io/#/archetype) 点击了解详情。


### SWAK Components
此外，我们还提供了一些非常有用的通用组件，这些组件可以帮助我们提升研发效率。

这些功能组件被收拢在[`Swak components`目录](https://colley.github.io/#/components/swak-extension) 下面。