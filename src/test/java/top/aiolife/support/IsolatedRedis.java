package top.aiolife.support;

import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.test.context.DynamicPropertyRegistrar;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.wait.strategy.Wait;

/** 随测试上下文启动独立 Redis，避免连接开发环境的缓存和会话。 */
@TestConfiguration(proxyBeanMethods = false)
public class IsolatedRedis {
    @Bean(initMethod = "start", destroyMethod = "stop")
    GenericContainer<?> isolatedRedisServer() {
        return new GenericContainer<>("redis:7-alpine").withExposedPorts(6379).waitingFor(Wait.forListeningPort());
    }

    @Bean
    DynamicPropertyRegistrar redisProperties(GenericContainer<?> isolatedRedisServer) {
        return properties -> {
            properties.add("spring.data.redis.host", isolatedRedisServer::getHost);
            properties.add("spring.data.redis.port", () -> isolatedRedisServer.getMappedPort(6379));
            properties.add("spring.data.redis.password", () -> "");
        };
    }
}
