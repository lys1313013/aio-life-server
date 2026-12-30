package top.aiolife.system.service;

import cn.dev33.satoken.stp.StpUtil;
import io.minio.MinioClient;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.concurrent.locks.ReentrantLock;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.aop.framework.ProxyFactory;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.AnnotationTransactionAttributeSource;
import org.springframework.transaction.interceptor.TransactionInterceptor;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.config.MinioConfig;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.service.impl.AttachmentServiceImpl;
import top.aiolife.support.ImageFixtures;
import top.aiolife.system.mapper.StorageFileReferenceMapper;
import top.aiolife.system.mapper.StorageObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** H2真实事务+Mapper；用线程互斥实现Redis锁测试替身，MinIO无外部副作用。 */
class StorageUploadCoordinationTest extends top.aiolife.support.AttachmentDatabaseFixture {
    MinioUtil uploads;
    MinioClient deletes;
    StorageObjectLock locks;
    StorageAdminService admin;
    AttachmentServiceImpl files;
    ExecutorService executor;
    CountDownLatch written, finish;
    AtomicReference<String> key;
    boolean failSave;
    final Map<String, ReentrantLock> mutexes = new ConcurrentHashMap<>();

    @BeforeEach
    void setup() throws Exception {
        written = new CountDownLatch(1);
        finish = new CountDownLatch(1);
        key = new AtomicReference<>();
        executor = Executors.newSingleThreadExecutor();
        jdbc.execute("DELETE FROM cbti_personality");
        var redis = mock(RedissonClient.class);
        when(redis.getLock(anyString())).thenAnswer(call -> {
            var mutex = mutexes.computeIfAbsent(call.getArgument(0), ignored -> new ReentrantLock());
            var lock = mock(RLock.class);
            when(lock.tryLock()).thenAnswer(ignored -> mutex.tryLock());
            when(lock.isHeldByCurrentThread()).thenAnswer(ignored -> mutex.isHeldByCurrentThread());
            doAnswer(ignored -> {
                        mutex.unlock();
                        return null;
                    })
                    .when(lock)
                    .unlock();
            return lock;
        });
        locks = new StorageObjectLock(redis);
        uploads = mock(MinioUtil.class);
        deletes = mock(MinioClient.class);
        doAnswer(call -> {
                    key.set(call.getArgument(1));
                    return null;
                })
                .when(uploads)
                .putObject(anyString(), anyString(), any(), anyLong(), anyString());
        var config = new MinioConfig();
        config.setBucketName("business");
        var objectStorage = proxy(new top.aiolife.record.service.VideoCoverStorage(
                session.getMapper(StorageObjectMapper.class), locks, uploads, config));
        var target =
                new AttachmentServiceImpl(
                        uploads,
                        objectStorage,
                        session.getMapper(StorageObjectMapper.class),
                        mock(top.aiolife.record.service.ExternalResourceService.class)) {
                    @Override
                    public boolean save(AttachmentEntity entity) {
                        boolean saved = super.save(entity);
                        written.countDown();
                        try {
                            if (!finish.await(10, TimeUnit.SECONDS)) {
                                throw new IllegalStateException("test timeout");
                            }
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new IllegalStateException(e);
                        }
                        if (failSave) {
                            throw new IllegalStateException("simulated persistence failure");
                        }
                        return saved;
                    }
                };
        ReflectionTestUtils.setField(target, "baseMapper", session.getMapper(IAttachmentMapper.class));
        var proxy = new ProxyFactory(target);
        proxy.setProxyTargetClass(true);
        var interceptor = new TransactionInterceptor();
        interceptor.setTransactionManager(manager);
        interceptor.setTransactionAttributeSource(new AnnotationTransactionAttributeSource());
        proxy.addAdvice(interceptor);
        files = (AttachmentServiceImpl) proxy.getProxy();
        admin = new StorageAdminService(
                config,
                mock(StorageListClient.class),
                deletes,
                new StorageFileReferenceGuard(
                        session.getMapper(StorageFileReferenceMapper.class),
                        session.getMapper(StorageObjectMapper.class)),
                locks);
    }

    @AfterEach
    void close() throws Exception {
        finish.countDown();
        executor.shutdown();
        assertTrue(executor.awaitTermination(10, TimeUnit.SECONDS));
    }

    Future<?> upload() {
        return executor.submit(() -> {
            try (var login = mockStatic(StpUtil.class)) {
                login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
                files.upload(
                        new MockMultipartFile("file", "image.png", "image/png", ImageFixtures.image("png")),
                        AttachmentBizType.AVATAR);
            }
        });
    }

    @Test
    void 未提交上传阻止管理员删除且提交后引用继续保护() throws Exception {
        var result = upload();
        assertTrue(written.await(10, TimeUnit.SECONDS));
        assertEquals(0, jdbc.queryForObject("SELECT COUNT(*) FROM attachment", Integer.class));
        assertEquals(
                409,
                assertThrows(ResponseStatusException.class, () -> admin.delete(key.get()))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(deletes);
        finish.countDown();
        result.get(10, TimeUnit.SECONDS);
        assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM attachment", Integer.class));
        assertEquals(
                409,
                assertThrows(ResponseStatusException.class, () -> admin.delete(key.get()))
                        .getStatusCode()
                        .value());
        verifyNoInteractions(deletes);
        assertTrue(mutexes.values().stream().noneMatch(ReentrantLock::isLocked));
    }

    @Test
    void 回滚不删除共享字节但仍释放对象锁() throws Exception {
        failSave = true;
        var result = upload();
        assertTrue(written.await(10, TimeUnit.SECONDS));
        finish.countDown();
        assertThrows(ExecutionException.class, () -> result.get(10, TimeUnit.SECONDS));
        verify(uploads, never()).removeObject(anyString(), anyString());
        assertEquals(0, jdbc.queryForObject("SELECT count(*) FROM attachment", Integer.class));
        assertTrue(mutexes.values().stream().noneMatch(ReentrantLock::isLocked));
        admin.delete(key.get());
        verify(deletes).removeObject(any());
    }

    @Test
    void 未经事务代理的上传在写对象前被拒绝() {
        assertThrows(IllegalStateException.class, () -> locks.holdUntilTransactionCompletion("business", "image.png"));
        assertTrue(mutexes.isEmpty());
    }

    @Test
    void 复用现有对象也持锁直到业务事务提交() throws Exception {
        var result = upload();
        assertTrue(written.await(10, TimeUnit.SECONDS));
        finish.countDown();
        result.get(10, TimeUnit.SECONDS);
        String objectKey = key.get();
        var file = session.getMapper(IAttachmentMapper.class).selectList(null).getFirst();
        var storage = proxy(new top.aiolife.record.service.VideoCoverStorage(
                session.getMapper(StorageObjectMapper.class), locks, uploads, new MinioConfig()));
        transaction.executeWithoutResult(t -> {
            storage.hold(file.getStorageObjectId());
            assertTrue(mutexes.values().stream().anyMatch(ReentrantLock::isHeldByCurrentThread));
            assertEquals(objectKey, key.get());
        });
        assertTrue(mutexes.values().stream().noneMatch(ReentrantLock::isLocked));
    }
}
