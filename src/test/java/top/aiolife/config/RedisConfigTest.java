package top.aiolife.config;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.cache.RedisCache;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.service.TimeTrackerCategoryCache;
import top.aiolife.sso.service.UserAvatarFileService;
import top.aiolife.sso.service.UserProfileCache;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;

/** 直接检查 Redis 读写的 JSON 格式，不连接外部服务。 */
class RedisConfigTest {
    private final JsonMapper json = JsonConfig.apiMapper();

    @Test
    void testCategory_分类缓存读写普通数组且保留字符串大整数和本地时间() {
        var manager = new RedisConfig().cacheManager(mock(RedisConnectionFactory.class), json);
        manager.afterPropertiesSet();
        var config = manager.getCacheConfigurations().get(TimeTrackerCategoryCache.CACHE_NAME);
        assertEquals(
                TimeTrackerCategoryCache.CACHE_NAME + ":", config.getKeyPrefixFor(TimeTrackerCategoryCache.CACHE_NAME));
        assertEquals(Duration.ofMinutes(5), config.getTtlFunction().getTimeToLive("key", null));
        var pair = config.getValueSerializationPair();
        var stored = UTF_8.encode("""
                [{"id":"9223372036854775806","parentId":null,"isEnabled":0,"createTime":"2026-10-28 12:30:00"}]
                """);
        var rows = assertInstanceOf(List.class, pair.getReader().read(stored));
        var row = assertInstanceOf(TimeTrackerCategoryEntity.class, rows.getFirst());
        assertEquals(9223372036854775806L, row.getId());
        assertEquals(LocalDateTime.of(2026, 10, 28, 12, 30), row.getCreateTime());
        assertNull(row.getParentId());
        assertEquals(0, row.getIsEnabled());

        var encoded = json.readTree(UTF_8.decode(pair.getWriter().write(rows)).toString());
        assertTrue(encoded.isArray());
        var first = encoded.get(0);
        assertFalse(first.has("@class"));
        assertEquals("9223372036854775806", first.get("id").stringValue());
        assertEquals("2026-10-28 12:30:00", first.get("createTime").stringValue());
        assertTrue(first.get("isEnabled").isIntegralNumber());
        assertEquals("[]", UTF_8.decode(pair.getWriter().write(List.of())).toString());
    }

    @Test
    void testProfile_资料保留大整数和角色且头像不携带实例地址() {
        var manager = new RedisConfig().cacheManager(mock(RedisConnectionFactory.class), json);
        manager.afterPropertiesSet();
        var config = manager.getCacheConfigurations().get(UserProfileCache.CACHE_NAME);
        assertEquals(Duration.ofHours(1), config.getTtlFunction().getTimeToLive("key", null));
        var pair = config.getValueSerializationPair();
        var profile = new UserProfileCache.Profile(
                9223372036854775806L,
                "昵称",
                "account",
                true,
                false,
                "+86 ****1234",
                null,
                null,
                List.of("user", "admin"),
                new UserAvatarFileService.AvatarSource("file", "a".repeat(64), "image/png"));
        assertEquals(profile, pair.getReader().read(pair.getWriter().write(profile)));
        String stored = UTF_8.decode(pair.getWriter().write(profile)).toString();
        assertFalse(stored.contains("avatarUrl"));
        assertFalse(stored.contains("@class"));
    }

    @Test
    void testDefault_通用缓存保留类型标记并使用数值主键() {
        var manager = new RedisConfig().cacheManager(mock(RedisConnectionFactory.class), json);
        manager.afterPropertiesSet();
        var cache = assertInstanceOf(RedisCache.class, manager.getCache("other"));
        var pair = cache.getCacheConfiguration().getValueSerializationPair();
        var stored = UTF_8.encode("""
                {"@class":"top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity","id":9223372036854775806}
                """);
        var row = assertInstanceOf(
                TimeTrackerCategoryEntity.class, pair.getReader().read(stored));
        assertEquals(9223372036854775806L, row.getId());
        var encoded = json.readTree(UTF_8.decode(pair.getWriter().write(row)).toString());
        assertEquals(
                TimeTrackerCategoryEntity.class.getName(), encoded.get("@class").stringValue());
        assertTrue(encoded.get("id").isIntegralNumber());
    }
}
