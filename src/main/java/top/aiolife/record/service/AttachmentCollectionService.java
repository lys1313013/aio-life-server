package top.aiolife.record.service;

import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.AttachmentCollectionMapper;
import top.aiolife.system.mapper.StorageObjectMapper;

/** 未绑定附件先过期，再清理无引用对象；来源成功后不按时间清理。 */
@Service
@Slf4j
@RequiredArgsConstructor
public class AttachmentCollectionService {
    private final AttachmentCollectionMapper attachments;
    private final StorageObjectMapper objects;
    private final StorageObjectLock locks;
    private final MinioUtil minio;
    @Transactional
    public void expire() { attachments.expireUnbound(); attachments.purgeFinishedJobs(); }
    @Transactional(rollbackFor=Exception.class)
    public void collectOrphan(String bucket,String key) throws Exception {
        if(!key.matches("objects/[0-9a-f]{2}/[0-9a-f]{64}\\.(jpg|png|gif|bmp|webp|bin)")) return;
        locks.holdUntilTransactionCompletion(bucket,key);
        if (objects.countStoredObject(bucket,key) == 0) {
            minio.removeObject(bucket,key);
            log.info("已回收无索引附件 bucket={}, key={}", bucket, key);
        }
    }
    @Transactional(rollbackFor=Exception.class)
    public void collect(String bucket, long id) throws Exception {
        var snapshot=objects.selectById(id);
        if(snapshot==null || !bucket.equals(snapshot.getBucket())) return;
        locks.holdUntilTransactionCompletion(snapshot.getBucket(),snapshot.getObjectKey());
        var current=objects.lockPresent(id);
        if(current==null || !bucket.equals(current.getBucket())
                || !snapshot.getObjectKey().equals(current.getObjectKey()) || objects.references(id)>0) return;
        // 先提交对象行删除，再持锁删除字节；回滚不删字节，外部失败交给孤立字节扫描重试。
        if (objects.deletePhysical(id) != 1) return;
        TransactionSynchronizationManager.registerSynchronization(
            new TransactionSynchronization() {
                @Override public void afterCommit() {
                    try {
                        minio.removeObject(bucket, current.getObjectKey());
                        log.info("已回收无引用附件 bucket={}, key={}, objectId={}", bucket, current.getObjectKey(), id);
                    } catch (Exception e) {
                        log.warn("附件字节删除失败，等待下次复查 bucket={}, key={}, objectId={}, cause={}",
                                bucket, current.getObjectKey(), id, e.getClass().getSimpleName());
                    }
                }
            });
    }
}
