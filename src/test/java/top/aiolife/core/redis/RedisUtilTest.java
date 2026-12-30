package top.aiolife.core.redis;

import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.data.redis.core.types.Expiration;
import top.aiolife.config.JsonConfig;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class RedisUtilTest {
    @Mock
    private StringRedisTemplate template;

    @Mock
    private ValueOperations<String, String> values;

    record Entry(Long id) {}

    @Test
    void testObject_字符串缓存保留大整数和过期时间() {
        when(template.opsForValue()).thenReturn(values);
        var redis = new RedisUtil(template, JsonConfig.apiMapper());
        var entry = new Entry(9223372036854775806L);
        String json = "{\"id\":\"9223372036854775806\"}";
        redis.setObject("item", entry, 24, TimeUnit.HOURS);
        verify(values).set("item", json, Expiration.seconds(86400));
        when(values.get("item")).thenReturn(json);
        assertEquals(entry, redis.getObject("item", Entry.class));
    }

    @Test
    void testExpiration_写入保持原子过期参数且续期正数不足一毫秒按一毫秒() {
        when(template.opsForValue()).thenReturn(values);
        var redis = new RedisUtil(template, JsonConfig.apiMapper());
        redis.set("key", "data", 1234, TimeUnit.MILLISECONDS);
        verify(values).set("key", "data", Expiration.milliseconds(1234));
        when(values.setIfAbsent("lock", "owner", Expiration.seconds(60))).thenReturn(true);
        assertTrue(redis.setIfAbsent("lock", "owner", 1, TimeUnit.MINUTES));
        when(template.expire("key", Expiration.milliseconds(1))).thenReturn(true);
        assertTrue(redis.expire("key", 1, TimeUnit.MICROSECONDS));
    }
}
