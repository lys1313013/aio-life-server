package top.aiolife.config;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** 与分布式锁测试共用隔离 Redis，只操作本用例生成的键。 */
@EnabledIfEnvironmentVariable(named = "AIO_LOCK_TEST_REDIS_PORT", matches = ".+")
class SaTokenRedisDaoTest {

    @Test
    void 新会话独立存取且检索结果可直接传回持久层() {
        int port = Integer.parseInt(System.getenv("AIO_LOCK_TEST_REDIS_PORT"));
        var factory = new LettuceConnectionFactory("127.0.0.1", port);
        try {
            factory.afterPropertiesSet();
            var redis = new StringRedisTemplate(factory);
            var dao = new SaTokenRedisDao();
            dao.init(factory);
            String prefix = "test:" + UUID.randomUUID() + ":";
            String key = prefix + "session";
            redis.opsForValue().set(key, "old", Duration.ofMinutes(1));
            try {
                assertNull(dao.get(key));
                dao.set(key, "current", 60);
                var keys = dao.searchData(prefix, "session", 0, -1, true);
                assertEquals(List.of(key), keys);
                assertEquals("current", dao.get(keys.getFirst()));
                dao.update(key, "updated");
                assertEquals("updated", dao.get(key));
                assertTrue(dao.getTimeout(key) > 0);
                dao.delete(key);
                assertNull(dao.get(key));
                assertEquals("old", redis.opsForValue().get(key));
            } finally {
                dao.delete(key);
                redis.delete(key);
            }
        } finally {
            factory.destroy();
        }
    }
}
