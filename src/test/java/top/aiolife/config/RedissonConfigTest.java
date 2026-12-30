package top.aiolife.config;

import java.time.Duration;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.StringCodec;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.redis.autoconfigure.DataRedisAutoConfiguration;
import org.springframework.boot.data.redis.autoconfigure.DataRedisConnectionDetails;
import org.springframework.boot.data.redis.autoconfigure.DataRedisProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.matches;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class RedissonConfigTest {
    private final RedissonConfig config = new RedissonConfig();

    @Test
    void createConfig_复用连接认证数据库和超时() {
        var details = mock(DataRedisConnectionDetails.class);
        var standalone = mock(DataRedisConnectionDetails.Standalone.class);
        when(details.getStandalone()).thenReturn(standalone);
        when(standalone.getHost()).thenReturn("redis.internal");
        when(standalone.getPort()).thenReturn(6380);
        when(standalone.getDatabase()).thenReturn(3);
        when(details.getUsername()).thenReturn("app");
        when(details.getPassword()).thenReturn("password");
        var properties = new DataRedisProperties();
        properties.getSsl().setEnabled(true);
        properties.setTimeout(Duration.ofSeconds(2));
        properties.setConnectTimeout(Duration.ofSeconds(4));
        var clientConfig = config.createConfig(details, properties);
        var server = clientConfig.useSingleServer();
        assertEquals("rediss://redis.internal:6380", server.getAddress());
        assertEquals(3, server.getDatabase());
        assertEquals("app", clientConfig.getUsername());
        assertEquals("password", clientConfig.getPassword());
        assertSame(StringCodec.INSTANCE, clientConfig.getCodec());
        assertEquals(2000, server.getTimeout());
        assertEquals(4000, server.getConnectTimeout());
    }

    @Test
    void createConfig_支持IPv6且空密码不启用认证() {
        var details = mock(DataRedisConnectionDetails.class);
        var standalone = mock(DataRedisConnectionDetails.Standalone.class);
        when(details.getStandalone()).thenReturn(standalone);
        when(standalone.getHost()).thenReturn("::1");
        when(standalone.getPort()).thenReturn(6379);
        when(details.getPassword()).thenReturn("");
        var clientConfig = config.createConfig(details, new DataRedisProperties());
        assertEquals("redis://[::1]:6379", clientConfig.useSingleServer().getAddress());
        assertNull(clientConfig.getUsername());
        assertNull(clientConfig.getPassword());
    }

    @Test
    void createConfig_集群配置不能静默连接默认单节点() {
        var details = mock(DataRedisConnectionDetails.class);
        when(details.getCluster()).thenReturn(mock(DataRedisConnectionDetails.Cluster.class));
        assertThrows(IllegalStateException.class, () -> config.createConfig(details, new DataRedisProperties()));
    }

    @Test
    @EnabledIfEnvironmentVariable(named = "AIO_LOCK_TEST_REDIS_PORT", matches = ".+")
    void redissonClient_自动配置共存且保留Lettuce连接() {
        new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(DataRedisAutoConfiguration.class))
                .withUserConfiguration(RedissonConfig.class)
                .withPropertyValues(
                        "spring.data.redis.host=127.0.0.1",
                        "spring.data.redis.port=" + System.getenv("AIO_LOCK_TEST_REDIS_PORT"),
                        "spring.data.redis.database=2")
                .run(context -> {
                    assertNull(context.getStartupFailure());
                    assertInstanceOf(LettuceConnectionFactory.class, context.getBean(RedisConnectionFactory.class));
                    var client = context.getBean(RedissonClient.class);
                    assertEquals(2, client.getConfig().useSingleServer().getDatabase());
                    assertTrue(client.getLock("test:config").tryLock());
                    client.getLock("test:config").unlock();
                });
    }

    @Test
    void createConfig_rediss连接URL不能降级为明文() {
        var details = mock(DataRedisConnectionDetails.class);
        var standalone = mock(DataRedisConnectionDetails.Standalone.class);
        when(details.getStandalone()).thenReturn(standalone);
        when(standalone.getHost()).thenReturn("redis.internal");
        when(standalone.getPort()).thenReturn(6380);
        var properties = new DataRedisProperties();
        properties.setUrl("rediss://redis.internal:6380");
        assertEquals(
                "rediss://redis.internal:6380",
                config.createConfig(details, properties).useSingleServer().getAddress());
    }
}
