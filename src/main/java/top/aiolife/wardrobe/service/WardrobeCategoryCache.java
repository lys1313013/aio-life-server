package top.aiolife.wardrobe.service;

import java.time.Duration;
import java.util.List;
import java.util.UUID;
import java.util.function.Supplier;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.wardrobe.pojo.vo.CategoryVO;

/** 按用户缓存完整分类树。共用 Redis 哈希标签，预设变更只需删除一个版本键。 */
@Component
@RequiredArgsConstructor
@Slf4j
public class WardrobeCategoryCache {
    private static final String PREFIX = "{wardrobeCategory:v1}:";
    private static final String PRESET_VERSION = PREFIX + "preset";
    private static final Duration TTL = Duration.ofMinutes(5);
    private static final TypeReference<List<CategoryVO>> TREE = new TypeReference<>() {};

    /** 预设版本丢失时生成新版本。首次未命中时保留回源令牌，后续并发请求不覆盖它。 */
    private static final DefaultRedisScript<String> READ = new DefaultRedisScript<>("""
            local version = redis.call('GET', KEYS[1])
            if not version then
                version = ARGV[1]
                redis.call('SET', KEYS[1], version)
            end
            if redis.call('HGET', KEYS[2], 'version') == version then
                return redis.call('HGET', KEYS[2], 'tree') or ''
            end
            redis.call('DEL', KEYS[2])
            redis.call('HSET', KEYS[2], 'version', version, 'pending', ARGV[1])
            redis.call('EXPIRE', KEYS[2], 30)
            return nil
            """, String.class);

    /** 个人失效会删除令牌，预设失效会改变版本。两者均未变化时才允许回填。 */
    private static final DefaultRedisScript<Long> FILL = new DefaultRedisScript<>("""
            if redis.call('HGET', KEYS[2], 'pending') ~= ARGV[1]
                or redis.call('HGET', KEYS[2], 'version') ~= redis.call('GET', KEYS[1]) then
                return 0
            end
            redis.call('HSET', KEYS[2], 'tree', ARGV[2])
            redis.call('HDEL', KEYS[2], 'pending')
            return redis.call('EXPIRE', KEYS[2], ARGV[3])
            """, Long.class);

    private final StringRedisTemplate redis;
    private final ObjectMapper json;

    public List<CategoryVO> list(long userId, Supplier<List<CategoryVO>> loader) {
        if (TransactionSynchronizationManager.isActualTransactionActive()) {
            return loader.get();
        }
        var keys = List.of(PRESET_VERSION, userKey(userId));
        String token = UUID.randomUUID().toString();
        String cached;
        try {
            cached = redis.execute(READ, keys, token);
            if (cached != null && !cached.isEmpty()) {
                return json.readValue(cached, TREE);
            }
        } catch (RuntimeException e) {
            log.warn("读取衣橱分类缓存失败，回源数据库", e);
            return loader.get();
        }

        List<CategoryVO> tree = loader.get();
        // 空字符串表示其他请求正在回源，只有拿到令牌的请求（nil）负责回填。
        if (cached != null) {
            return tree;
        }
        try {
            redis.execute(FILL, keys, token, json.writeValueAsString(tree), Long.toString(TTL.toSeconds()));
        } catch (RuntimeException e) {
            log.warn("写入衣橱分类缓存失败", e);
        }
        return tree;
    }

    public void evictUserAfterCommit(long userId) {
        evictAfterCommit(userKey(userId));
    }

    public void evictAllAfterCommit() {
        evictAfterCommit(PRESET_VERSION);
    }

    private static String userKey(long userId) {
        return PREFIX + "user:" + userId;
    }

    private void evictAfterCommit(String key) {
        if (!TransactionSynchronizationManager.isSynchronizationActive()) {
            evict(key);
            return;
        }
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                evict(key);
            }
        });
    }

    private void evict(String key) {
        try {
            redis.delete(key);
        } catch (RuntimeException e) {
            log.warn("清除衣橱分类缓存失败，等待缓存过期，key={}", key, e);
        }
    }
}
