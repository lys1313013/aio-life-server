package top.aiolife.core.lock;

import lombok.RequiredArgsConstructor;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.stereotype.Component;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/** 非阻塞分布式互斥；不指定租期，由 Redisson watchdog 续期。 */
@Component
@RequiredArgsConstructor
public class DistributedLockExecutor {

    private final RedissonClient redissonClient;

    /** 只观察当前锁状态，不占用锁。需要互斥的操作仍须使用 tryRun。 */
    public boolean isLocked(String key) {
        return redissonClient.getLock(key).isLocked();
    }

    public boolean tryRun(String key, Runnable action) {
        RLock lock = redissonClient.getLock(key);
        if (!lock.tryLock()) {
            return false;
        }
        try (var release = new LockRelease(lock)) {
            if (TransactionSynchronizationManager.isActualTransactionActive()
                    && TransactionSynchronizationManager.isSynchronizationActive()) {
                TransactionSynchronizationManager.registerSynchronization(release);
                release.deferred = true;
            }
            action.run();
            return true;
        }
    }

    /** 事务回调和当前作用域只释放一次。业务与解锁同时失败时，保留业务异常为主异常。 */
    @RequiredArgsConstructor
    private static final class LockRelease implements TransactionSynchronization, AutoCloseable {
        private final RLock lock;
        private boolean deferred;

        @Override
        public void afterCompletion(int status) {
            unlockIfOwned(lock);
        }

        @Override
        public void close() {
            if (!deferred) unlockIfOwned(lock);
        }
    }

    /**
     * 仅在 tryLock 成功后由持锁线程调用。Redisson 先停止本次续期，再原子校验归属并解锁。
     * 不提前查询归属，避免查询失败时跳过 unlock，导致后台持续续期。
     */
    public static void unlockIfOwned(RLock lock) {
        try {
            lock.unlock();
        } catch (IllegalMonitorStateException lostOwnership) {
            // 租期已过或锁已易主，Redis 没有释放其他持有者的锁。
        }
    }
}
