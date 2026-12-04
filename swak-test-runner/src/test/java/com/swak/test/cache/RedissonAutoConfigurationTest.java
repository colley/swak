package com.swak.test.cache;

import com.swak.cache.config.RedissonProperties;
import com.swak.cache.redis.SimpleRedisCacheProxy;
import com.swak.cache.spring.configuration.RedissonAutoConfiguration;
import com.swak.core.cache.DistributedCacheProxy;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.redisson.Redisson;
import org.redisson.api.RedissonClient;
import org.redisson.config.ClusterServersConfig;
import org.redisson.config.Config;
import org.redisson.config.SentinelServersConfig;
import org.redisson.config.SingleServerConfig;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.support.StaticApplicationContext;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.springframework.test.util.ReflectionTestUtils;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;

/**
 * Redisson 自动配置：条件开关、两个基础 Bean，以及从 {@code spring.redis} 推导 Redisson 配置的三条分支。
 * <p>
 * 除最后一条「真的创建一个客户端」外，其余用例都不建连：把 {@link RedissonClient} 以 Bean 形式提供即可让
 * {@code @ConditionalOnMissingBean} 短路工厂方法；配置推导走反射调私有方法，校验的是最终交给
 * {@code Redisson.create} 的那个 {@link Config} 对象。
 */
@DisplayName("Redisson 自动配置")
class RedissonAutoConfigurationTest {

    private static final String ENABLED = "spring.redis.redisson.enabled=true";

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(RedissonAutoConfiguration.class))
            .withPropertyValues(ENABLED)
            .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
            // 提供现成客户端，避免配置类真的去 Redisson.create()
            .withBean(RedissonClient.class, () -> mock(RedissonClient.class));

    // ------------------------------------------------------------------ 条件与 Bean 装配

    @Test
    @DisplayName("未开启 enabled 时整类不装配")
    void disabledByDefault() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedissonAutoConfiguration.class))
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context).doesNotHaveBean("swakRedisTemplate");
                    assertThat(context).doesNotHaveBean(DistributedCacheProxy.class);
                    assertThat(context).doesNotHaveBean(RedissonClient.class);
                });
    }

    @Test
    @DisplayName("enabled=true 时提供 swakRedisTemplate 与缓存代理")
    void createsTemplateAndProxy() {
        runner.run(context -> {
            assertThat(context).hasNotFailed();

            RedisTemplate<?, ?> template = context.getBean("swakRedisTemplate", RedisTemplate.class);
            assertThat(template.getKeySerializer()).isInstanceOf(StringRedisSerializer.class);
            assertThat(template.getConnectionFactory()).isNotNull();

            assertThat(context).hasSingleBean(DistributedCacheProxy.class);
            assertThat(context.getBean(DistributedCacheProxy.class)).isInstanceOf(SimpleRedisCacheProxy.class);
        });
    }

    @Test
    @DisplayName("用户已定义 swakRedisTemplate 时不覆盖")
    void keepsUserTemplate() {
        RedisTemplate<String, Object> existing = new RedisTemplate<>();
        existing.setConnectionFactory(mock(RedisConnectionFactory.class));

        runner.withBean("swakRedisTemplate", RedisTemplate.class, () -> existing)
                .run(context -> assertThat(context.getBean("swakRedisTemplate")).isSameAs(existing));
    }

    @Test
    @DisplayName("用户已定义 DistributedCacheProxy 时不覆盖")
    void keepsUserProxy() {
        DistributedCacheProxy existing = mock(DistributedCacheProxy.class);

        runner.withBean(DistributedCacheProxy.class, () -> existing)
                .run(context -> assertThat(context.getBean(DistributedCacheProxy.class)).isSameAs(existing));
    }

    @Test
    @DisplayName("用户已定义 RedissonClient 时工厂方法不执行")
    void keepsUserRedissonClient() {
        RedissonClient existing = mock(RedissonClient.class);

        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RedissonAutoConfiguration.class))
                .withPropertyValues(ENABLED)
                .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class))
                .withBean("userRedissonClient", RedissonClient.class, () -> existing)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBean(RedissonClient.class)).isSameAs(existing);
                });
    }

    // ------------------------------------------------------------------ 从 spring.redis 推导配置

    @Test
    @DisplayName("单机：地址补 redis://，数据库与默认超时生效")
    void singleServer() {
        Config config = buildConfig(redis -> {
            redis.setHost("127.0.0.1");
            redis.setPort(6380);
            redis.setDatabase(2);
        });

        assertThat(config.isSingleConfig()).isTrue();
        SingleServerConfig single = singleServer(config);
        assertThat(single.getAddress()).isEqualTo("redis://127.0.0.1:6380");
        assertThat(single.getDatabase()).isEqualTo(2);
        assertThat(single.getConnectTimeout()).isEqualTo(10_000);
    }

    @Test
    @DisplayName("单机：开启 SSL 时地址前缀换成 rediss://")
    void singleServerWithSsl() {
        Config config = buildConfig(redis -> {
            redis.setHost("redis.example.com");
            redis.setPort(6379);
            redis.getSsl().setEnabled(true);
        });

        assertThat(singleServer(config).getAddress()).isEqualTo("rediss://redis.example.com:6379");
    }

    @Test
    @DisplayName("单机：timeout 按毫秒透传，不再用默认值")
    void singleServerWithCustomTimeout() {
        Config config = buildConfig(redis -> {
            redis.setHost("127.0.0.1");
            redis.setPort(6379);
            redis.setTimeout(Duration.ofMillis(2500));
        });

        assertThat(singleServer(config).getConnectTimeout()).isEqualTo(2500);
    }

    @Test
    @DisplayName("哨兵：主节点名、节点地址补前缀、数据库与超时")
    void sentinelServers() {
        Config config = buildConfig(redis -> {
            DataRedisProperties.Sentinel sentinel = new DataRedisProperties.Sentinel();
            sentinel.setMaster("mymaster");
            sentinel.setNodes(List.of("127.0.0.1:26379", "rediss://10.0.0.1:26380"));
            redis.setSentinel(sentinel);
            redis.setDatabase(3);
            redis.setTimeout(Duration.ofSeconds(2));
        });

        assertThat(config.isSentinelConfig()).isTrue();
        SentinelServersConfig sentinel = sentinelConfig(config);
        assertThat(sentinel.getMasterName()).isEqualTo("mymaster");
        assertThat(sentinel.getSentinelAddresses())
                .containsExactly("redis://127.0.0.1:26379", "rediss://10.0.0.1:26380");
        assertThat(sentinel.getDatabase()).isEqualTo(3);
        assertThat(sentinel.getConnectTimeout()).isEqualTo(2000);
    }

    @Test
    @DisplayName("集群：节点地址补前缀，已有前缀保持不变")
    void clusterServers() {
        Config config = buildConfig(redis -> {
            DataRedisProperties.Cluster cluster = new DataRedisProperties.Cluster();
            cluster.setNodes(List.of("127.0.0.1:7000", "redis://127.0.0.1:7001", "rediss://10.0.0.2:7002"));
            redis.setCluster(cluster);
            redis.setTimeout(Duration.ofSeconds(5));
        });

        assertThat(config.isClusterConfig()).isTrue();
        ClusterServersConfig cluster = clusterConfig(config);
        assertThat(cluster.getNodeAddresses()).containsExactly(
                "redis://127.0.0.1:7000", "redis://127.0.0.1:7001", "rediss://10.0.0.2:7002");
        assertThat(cluster.getConnectTimeout()).isEqualTo(5000);
    }

    @Test
    @DisplayName("sentinel 优先于 cluster：两者都配时按哨兵处理")
    void sentinelWinsOverCluster() {
        Config config = buildConfig(redis -> {
            redis.setSentinel(new DataRedisProperties.Sentinel());
            redis.getSentinel().setMaster("m");
            redis.getSentinel().setNodes(List.of("127.0.0.1:26379"));
            redis.setCluster(new DataRedisProperties.Cluster());
            redis.getCluster().setNodes(List.of("127.0.0.1:7000"));
        });

        assertThat(config.isSentinelConfig()).isTrue();
        assertThat(config.isClusterConfig()).isFalse();
    }

    @Test
    @DisplayName("节点地址归一化：无协议时补 redis://")
    void convertNodes() {
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), new DataRedisProperties());

        String[] nodes = ReflectionTestUtils.invokeMethod(configuration, "convert",
                List.of("127.0.0.1:6379", "redis://a:1", "rediss://b:2"));

        assertThat(nodes).containsExactly("redis://127.0.0.1:6379", "redis://a:1", "rediss://b:2");
    }

    // ------------------------------------------------------------------ YAML 解析

    @Test
    @DisplayName("字符串 YAML 解析成 Config")
    void parseYamlText() {
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), new DataRedisProperties());

        Config parsed = ReflectionTestUtils.invokeMethod(configuration, "parseYaml",
                "singleServerConfig:\n  address: \"redis://127.0.0.1:6379\"\n");

        assertThat(parsed).isNotNull();
        assertThat(parsed.isSingleConfig()).isTrue();
        assertThat(singleServer(parsed).getAddress()).isEqualTo("redis://127.0.0.1:6379");
    }

    @Test
    @DisplayName("流式 YAML 解析成 Config")
    void parseYamlStream() {
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), new DataRedisProperties());

        Config parsed = ReflectionTestUtils.invokeMethod(configuration, "parseYaml",
                new java.io.ByteArrayInputStream(
                        "singleServerConfig:\n  address: \"redis://127.0.0.1:6379\"\n".getBytes()));

        assertThat(parsed.isSingleConfig()).isTrue();
    }

    @Test
    @DisplayName("非法 YAML 被包成 IllegalArgumentException 并说明只支持 YAML")
    void parseYamlFailure() {
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), new DataRedisProperties());

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(configuration, "parseYaml",
                "singleServerConfig: [unclosed"))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only YAML format is supported");
    }

    // ------------------------------------------------------------------ redissonClient 工厂

    @Test
    @DisplayName("config 属性非法时工厂方法不建连，直接抛解析异常")
    void redissonClientRejectsBadConfig() {
        RedissonProperties redisson = new RedissonProperties();
        redisson.setConfig("singleServerConfig: [unclosed");
        RedissonAutoConfiguration configuration = configuration(redisson, new DataRedisProperties());

        assertThatThrownBy(configuration::redissonClient)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only YAML format is supported");
    }

    @Test
    @DisplayName("file 指向不存在的资源时抛 IOException")
    void redissonClientMissingFile() {
        RedissonProperties redisson = new RedissonProperties();
        redisson.setFile("file:/tmp/swak-not-exists-redisson.yaml");
        RedissonAutoConfiguration configuration = configuration(redisson, new DataRedisProperties());

        assertThatThrownBy(configuration::redissonClient).isInstanceOf(IOException.class);
    }

    @Test
    @DisplayName("config 属性给合法 YAML 时直接按它建客户端")
    void redissonClientFromInlineYaml() throws Exception {
        RedissonProperties redisson = new RedissonProperties();
        redisson.setConfig("singleServerConfig:\n  address: \"redis://127.0.0.1:6390\"\n");
        RedissonAutoConfiguration configuration = configuration(redisson, new DataRedisProperties());

        assertThat(singleServer(captureCreatedConfig(configuration)).getAddress())
                .isEqualTo("redis://127.0.0.1:6390");
    }

    @Test
    @DisplayName("file 指向合法 YAML 时从文件读配置")
    void redissonClientFromFile(@TempDir Path dir) throws Exception {
        Path yaml = writeYaml(dir, "singleServerConfig:\n  address: \"redis://127.0.0.1:6391\"\n");
        RedissonProperties redisson = new RedissonProperties();
        redisson.setFile(yaml.toUri().toString());
        RedissonAutoConfiguration configuration = configuration(redisson, new DataRedisProperties());

        assertThat(singleServer(captureCreatedConfig(configuration)).getAddress())
                .isEqualTo("redis://127.0.0.1:6391");
    }

    @Test
    @DisplayName("file 内容非法时同样抛 IllegalArgumentException")
    void redissonClientFromBadFile(@TempDir Path dir) throws Exception {
        Path yaml = writeYaml(dir, "singleServerConfig: [unclosed");
        RedissonProperties redisson = new RedissonProperties();
        redisson.setFile(yaml.toUri().toString());
        RedissonAutoConfiguration configuration = configuration(redisson, new DataRedisProperties());

        assertThatThrownBy(configuration::redissonClient)
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only YAML format is supported");
    }

    @Test
    @DisplayName("流式 YAML 非法时抛 IllegalArgumentException")
    void parseYamlStreamFailure() {
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), new DataRedisProperties());

        assertThatThrownBy(() -> ReflectionTestUtils.invokeMethod(configuration, "parseYaml",
                new java.io.ByteArrayInputStream("singleServerConfig: [unclosed".getBytes())))
                .isInstanceOf(IllegalArgumentException.class)
                .hasMessageContaining("only YAML format is supported");
    }

    @Test
    @DisplayName("什么都不配时按 spring.redis 建出客户端，账号密码下沉到 Config")
    void redissonClientFromRedisProperties() throws Exception {
        DataRedisProperties redis = new DataRedisProperties();
        redis.setHost("127.0.0.1");
        redis.setPort(6379);
        redis.setUsername("swak-user");
        redis.setPassword("swak-pass");
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), redis);

        RedissonClient expected = mock(RedissonClient.class);
        try (MockedStatic<Redisson> mocked = Mockito.mockStatic(Redisson.class)) {
            ArgumentCaptor<Config> captor = ArgumentCaptor.forClass(Config.class);
            mocked.when(() -> Redisson.create(captor.capture())).thenReturn(expected);

            assertThat(configuration.redissonClient()).isSameAs(expected);

            Config captured = captor.getValue();
            assertThat(captured.isSingleConfig()).isTrue();
            assertThat(singleServer(captured).getAddress()).isEqualTo("redis://127.0.0.1:6379");
            // Redisson 4.x 起账号密码不再挂在 ServerConfig 上
            assertThat(captured.getUsername()).isEqualTo("swak-user");
            assertThat(captured.getPassword()).isEqualTo("swak-pass");
        }
    }

    @Test
    @DisplayName("真连本机 Redis：建出的客户端可以执行命令")
    void redissonClientConnectsRealRedis() throws Exception {
        Assumptions.assumeTrue(redisReachable(), "本机 Redis 6379 不可达，跳过真实建连");

        DataRedisProperties redis = new DataRedisProperties();
        redis.setHost("127.0.0.1");
        redis.setPort(6379);
        RedissonAutoConfiguration configuration = configuration(new RedissonProperties(), redis);

        RedissonClient client = configuration.redissonClient();
        try {
            assertThat(client.isShutdown()).isFalse();
            assertThat(client.getKeys().count()).isGreaterThanOrEqualTo(0L);
        } finally {
            client.shutdown();
        }
    }

    // ------------------------------------------------------------------ helpers

    private static Config buildConfig(java.util.function.Consumer<DataRedisProperties> customizer) {
        DataRedisProperties redis = new DataRedisProperties();
        customizer.accept(redis);
        return ReflectionTestUtils.invokeMethod(
                configuration(new RedissonProperties(), redis), "buildConfigFromRedisProperties");
    }

    private static RedissonAutoConfiguration configuration(RedissonProperties redisson, DataRedisProperties redis) {
        RedissonAutoConfiguration configuration = new RedissonAutoConfiguration();
        // 字段是 @Resource 注入的私有成员，反射填好后即可直接调工厂方法
        ReflectionTestUtils.setField(configuration, "redissonProperties", redisson);
        ReflectionTestUtils.setField(configuration, "redisProperties", redis);
        ReflectionTestUtils.setField(configuration, "ctx", new StaticApplicationContext());
        return configuration;
    }

    private static SingleServerConfig singleServer(Config config) {
        return (SingleServerConfig) ReflectionTestUtils.getField(config, "singleServerConfig");
    }

    private static SentinelServersConfig sentinelConfig(Config config) {
        return (SentinelServersConfig) ReflectionTestUtils.getField(config, "sentinelServersConfig");
    }

    private static ClusterServersConfig clusterConfig(Config config) {
        return (ClusterServersConfig) ReflectionTestUtils.getField(config, "clusterServersConfig");
    }

    /**
     * 拦截 {@code Redisson.create}，把真正传进去的配置取出来，避免为了断言配置而真建连。
     */
    private static Config captureCreatedConfig(RedissonAutoConfiguration configuration) throws IOException {
        try (MockedStatic<Redisson> mocked = Mockito.mockStatic(Redisson.class)) {
            ArgumentCaptor<Config> captor = ArgumentCaptor.forClass(Config.class);
            mocked.when(() -> Redisson.create(captor.capture())).thenReturn(mock(RedissonClient.class));

            configuration.redissonClient();
            return captor.getValue();
        }
    }

    private static Path writeYaml(Path dir, String content) throws IOException {
        Path yaml = dir.resolve("redisson.yaml");
        Files.writeString(yaml, content, StandardCharsets.UTF_8);
        return yaml;
    }

    private static boolean redisReachable() {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("127.0.0.1", 6379), 500);
            return true;
        } catch (IOException e) {
            return false;
        }
    }
}
