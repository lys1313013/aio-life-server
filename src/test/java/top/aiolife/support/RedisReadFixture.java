package top.aiolife.support;

import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReentrantLock;
import java.util.function.LongSupplier;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import top.aiolife.config.JsonConfig;
import top.aiolife.core.redis.RedisReadCache;
import top.aiolife.core.redis.RedisUtil;

import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** 在单元测试中模拟共享 Redis 的 JSON 往返、过期和互斥，不连接本机服务。 */
public final class RedisReadFixture {
    private record Stored(String json, long expiresAt) {}

    private RedisReadFixture() {}

    public static RedisReadCache cache() {
        return cache(System::nanoTime);
    }

    public static RedisReadCache cache(LongSupplier nanos) {
        var json = JsonConfig.apiMapper();
        var entries = new ConcurrentHashMap<String, Stored>();
        var redis = mock(RedisUtil.class);
        when(redis.getObject(anyString(), any())).thenAnswer(call -> {
            Stored value = entries.get(call.<String>getArgument(0));
            if (value == null || value.expiresAt() <= nanos.getAsLong()) {
                return null;
            }
            return json.readValue(value.json(), call.<Class<?>>getArgument(1));
        });
        doAnswer(call -> {
                    long seconds = call.getArgument(2);
                    Object value = call.getArgument(1);
                    entries.put(
                            call.getArgument(0),
                            new Stored(
                                    json.writeValueAsString(value),
                                    nanos.getAsLong() + TimeUnit.SECONDS.toNanos(seconds)));
                    return null;
                })
                .when(redis)
                .setObject(anyString(), any(), anyLong(), eq(TimeUnit.SECONDS));
        var client = mock(RedissonClient.class);
        var locks = new ConcurrentHashMap<String, RLock>();
        when(client.getLock(anyString()))
                .thenAnswer(call -> locks.computeIfAbsent(call.getArgument(0), key -> {
                    var mutex = new ReentrantLock();
                    var lock = mock(RLock.class);
                    try {
                        when(lock.tryLock(anyLong(), any(TimeUnit.class)))
                                .thenAnswer(invocation ->
                                        mutex.tryLock(invocation.getArgument(0), invocation.getArgument(1)));
                    } catch (InterruptedException e) {
                        throw new AssertionError(e);
                    }
                    doAnswer(invocation -> {
                                mutex.unlock();
                                return null;
                            })
                            .when(lock)
                            .unlock();
                    return lock;
                }));
        return new RedisReadCache(redis, client);
    }
}
