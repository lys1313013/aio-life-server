package top.aiolife.wardrobe.service;

import java.util.List;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.AbstractPlatformTransactionManager;
import org.springframework.transaction.support.DefaultTransactionStatus;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.containers.GenericContainer;
import top.aiolife.config.JsonConfig;
import top.aiolife.wardrobe.pojo.vo.CategoryVO;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/** 使用隔离 Redis 和两个缓存实例验证跨节点失效及慢查询交错。 */
class WardrobeCategoryCacheRedisTest {
    private static final GenericContainer<?> REDIS = new GenericContainer<>("redis:7-alpine").withExposedPorts(6379);
    private static LettuceConnectionFactory connection;
    private static StringRedisTemplate redis;
    private WardrobeCategoryCache first;
    private WardrobeCategoryCache second;

    @BeforeAll
    static void connect() {
        REDIS.start();
        connection = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        connection.afterPropertiesSet();
        redis = new StringRedisTemplate(connection);
    }

    @AfterAll
    static void close() {
        if (connection != null) {
            connection.destroy();
        }
        REDIS.stop();
    }

    @BeforeEach
    void setup() {
        first = new WardrobeCategoryCache(redis, JsonConfig.apiMapper());
        second = new WardrobeCategoryCache(redis, JsonConfig.apiMapper());
        first.evictAllAfterCommit();
    }

    @Test
    void 跨实例命中完整树和空列表且个人失效不影响其他用户() {
        var original = tree("运动");
        first.list(11L, () -> original);
        first.list(12L, List::of);
        assertEquals(original, second.list(11L, () -> fail("应命中完整树")));
        assertTrue(second.list(12L, () -> fail("应命中空列表")).isEmpty());
        long ttl = redis.getExpire("{wardrobeCategory:v1}:user:11");
        assertTrue(ttl > 290 && ttl <= 300);

        second.evictUserAfterCommit(11L);
        assertEquals(tree("通勤"), first.list(11L, () -> tree("通勤")));
        assertTrue(first.list(12L, () -> fail("不应清理其他用户")).isEmpty());

        second.evictAllAfterCommit();
        assertEquals(tree("甲"), first.list(11L, () -> tree("甲")));
        assertEquals(tree("乙"), second.list(12L, () -> tree("乙")));
    }

    @Test
    void 并发未命中不抢占首次查询的回填令牌() {
        first.list(11L, () -> {
            assertEquals(tree("并发"), second.list(11L, () -> tree("并发")));
            return tree("首次");
        });
        assertEquals(tree("首次"), second.list(11L, () -> fail("应由首次请求回填")));
    }

    @Test
    void 失效前启动的慢查询不能重新发布旧树() {
        first.list(11L, () -> {
            second.evictUserAfterCommit(11L);
            return tree("旧个人分类");
        });
        assertEquals(tree("新个人分类"), second.list(11L, () -> tree("新个人分类")));

        first.list(12L, () -> {
            second.evictAllAfterCommit();
            return tree("旧预设");
        });
        assertEquals(tree("新预设"), second.list(12L, () -> tree("新预设")));
    }

    @Test
    void 事务内绕过缓存且回滚保留原值并在提交后失效() {
        var tx = new TransactionTemplate(new TestTransactionManager());
        first.list(11L, () -> tree("原值"));
        tx.executeWithoutResult(status -> {
            first.evictUserAfterCommit(11L);
            first.evictAllAfterCommit();
            assertEquals(tree("未提交"), second.list(11L, () -> tree("未提交")));
            status.setRollbackOnly();
        });
        assertEquals(tree("原值"), second.list(11L, () -> fail("回滚应保留缓存")));
        tx.executeWithoutResult(status -> {
            first.evictUserAfterCommit(11L);
            assertTrue(redis.hasKey("{wardrobeCategory:v1}:user:11"));
        });
        assertEquals(tree("已提交"), second.list(11L, () -> tree("已提交")));
    }

    private static List<CategoryVO> tree(String name) {
        var preset = new CategoryVO();
        preset.setId(9007199254740993L);
        preset.setPreset(true);
        preset.setName("上衣");
        var child = new CategoryVO();
        child.setId(2L);
        child.setParentId(preset.getId());
        child.setPreset(false);
        child.setName(name);
        child.setChildren(List.of());
        preset.setChildren(List.of(child));
        return List.of(preset);
    }

    private static class TestTransactionManager extends AbstractPlatformTransactionManager {
        @Override
        protected Object doGetTransaction() {
            return new Object();
        }

        @Override
        protected void doBegin(Object transaction, TransactionDefinition definition) {}

        @Override
        protected void doCommit(DefaultTransactionStatus status) {}

        @Override
        protected void doRollback(DefaultTransactionStatus status) {}
    }
}
