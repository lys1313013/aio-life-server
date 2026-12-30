package top.aiolife.core.lock;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class DistributedLockExecutorTest {
    private final RedissonClient client = mock(RedissonClient.class);
    private final RLock lock = mock(RLock.class);
    private final DistributedLockExecutor executor = new DistributedLockExecutor(client);
    private final Runnable action = mock(Runnable.class);

    private void acquired() {
        when(client.getLock("key")).thenReturn(lock);
        when(lock.tryLock()).thenReturn(true);
    }

    @AfterEach
    void cleanup() {
        TransactionSynchronizationManager.clear();
    }

    @Test
    void isLocked_只读检查不参与锁竞争且失败不得返回空闲() {
        when(client.getLock("key")).thenReturn(lock);
        when(lock.isLocked()).thenReturn(true, false).thenThrow(new IllegalStateException("Redis unavailable"));
        assertTrue(executor.isLocked("key"));
        assertFalse(executor.isLocked("key"));
        assertThrows(IllegalStateException.class, () -> executor.isLocked("key"));
        verify(lock, times(3)).isLocked();
        verifyNoMoreInteractions(lock);
    }

    @Test
    void tryRun_竞争失败不执行也不解锁() {
        when(client.getLock("key")).thenReturn(lock);
        assertFalse(executor.tryRun("key", action));
        verifyNoInteractions(action);
        verify(lock, never()).unlock();
    }

    @Test
    void tryRun_成功执行并释放自己的锁() {
        acquired();
        assertTrue(executor.tryRun("key", action));
        verify(action).run();
        verify(lock).unlock();
    }

    @Test
    void tryRun_业务抛错也释放锁并保留异常() {
        acquired();
        var failure = new IllegalArgumentException("failure");
        doThrow(failure).when(action).run();
        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> executor.tryRun("key", action)));
        verify(lock).unlock();
    }

    @Test
    void tryRun_业务和解锁都失败时保留原始异常及解锁原因() {
        acquired();
        var failure = new IllegalArgumentException("business failure");
        var unlockFailure = new IllegalStateException("Redis unavailable");
        doThrow(failure).when(action).run();
        doThrow(unlockFailure).when(lock).unlock();

        assertSame(failure, assertThrows(IllegalArgumentException.class, () -> executor.tryRun("key", action)));
        assertArrayEquals(new Throwable[] {unlockFailure}, failure.getSuppressed());
        verify(lock).unlock();
    }

    @Test
    void tryRun_失去锁所有权不能解锁其他实例() {
        acquired();
        doThrow(new IllegalMonitorStateException("expired")).when(lock).unlock();
        assertTrue(executor.tryRun("key", action));
        verify(lock, never()).isHeldByCurrentThread();
        verify(lock).unlock();
        verify(lock, never()).forceUnlock();
    }

    @Test
    void tryRun_解锁直接停止续期且不能吞掉通信异常() {
        acquired();
        var failure = new IllegalStateException("Redis unavailable");
        doThrow(failure).when(lock).unlock();
        assertSame(failure, assertThrows(IllegalStateException.class, () -> executor.tryRun("key", action)));
        verify(lock, never()).isHeldByCurrentThread();
    }

    @Test
    void tryRun_事务提交后才解锁() {
        verifyTransactionRelease(TransactionSynchronization.STATUS_COMMITTED);
    }

    @Test
    void tryRun_事务回滚后也解锁() {
        verifyTransactionRelease(TransactionSynchronization.STATUS_ROLLED_BACK);
    }

    private void verifyTransactionRelease(int status) {
        acquired();
        TransactionSynchronizationManager.setActualTransactionActive(true);
        TransactionSynchronizationManager.initSynchronization();
        executor.tryRun("key", action);
        verify(lock, never()).unlock();
        TransactionSynchronizationManager.getSynchronizations().forEach(s -> s.afterCompletion(status));
        verify(lock).unlock();
    }
}
