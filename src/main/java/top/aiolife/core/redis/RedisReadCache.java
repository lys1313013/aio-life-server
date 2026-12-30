package top.aiolife.core.redis;

import java.util.concurrent.TimeUnit;
import java.util.function.ToLongFunction;
import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import top.aiolife.core.lock.DistributedLockExecutor;

/** 外部读取结果只存 Redis。相同请求在未命中时合并，等待锁后再次检查，失败不回填。 */
@Component
@RequiredArgsConstructor
public class RedisReadCache {
    private final RedisUtil redis;
    private final RedissonClient locks;

    @FunctionalInterface
    public interface Loader<T, E extends Exception> {
        T load() throws E;
    }

    public <T, E extends Exception> T read(String key, Class<T> type, ToLongFunction<T> ttlSeconds, Loader<T, E> loader)
            throws E {
        return read(key, type, ttlSeconds, false, loader);
    }

    public <T, E extends Exception> T read(
            String key, Class<T> type, ToLongFunction<T> ttlSeconds, boolean refresh, Loader<T, E> loader) throws E {
        T hit = refresh ? null : redis.getObject(key, type);
        if (hit != null) {
            return hit;
        }
        RLock lock = locks.getLock("lock:read:" + key);
        try {
            if (!lock.tryLock(25, TimeUnit.SECONDS)) {
                throw new IllegalStateException("等待外部数据超时，请稍后重试");
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("等待外部数据时被中断", e);
        }
        try {
            hit = refresh ? null : redis.getObject(key, type);
            if (hit != null) {
                return hit;
            }
            T value = loader.load();
            if (value != null) {
                put(key, value, ttlSeconds.applyAsLong(value));
            }
            return value;
        } finally {
            DistributedLockExecutor.unlockIfOwned(lock);
        }
    }

    public void put(String key, Object value, long ttlSeconds) {
        if (ttlSeconds > 0) {
            redis.setObject(key, value, ttlSeconds, TimeUnit.SECONDS);
        }
    }
}
