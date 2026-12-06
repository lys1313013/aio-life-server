package top.aiolife.record.autotask;

import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.StatObjectArgs;
import io.minio.errors.ErrorResponseException;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.config.MinioConfig;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import top.aiolife.record.service.AttachmentCollectionService;
import top.aiolife.system.mapper.StorageObjectMapper;

@Component
@RequiredArgsConstructor
@Slf4j
@ConditionalOnProperty(name="aio.life.scheduling.enabled",havingValue="true",matchIfMissing=true)
public class AttachmentCollectionTask {
    private static final String OWNER_KEY = ".aio-life/attachment-collection-owner";
    private static final String OWNER_METADATA = "database-id";
    private static final int SCAN_BATCH_SIZE = 1000;
    private static final String SCAN_CURSOR = "attachment:orphan-scan:cursor:";
    private final AttachmentCollectionService collection;
    private final DistributedLockExecutor locks;
    private final RedisUtil redis;
    private final StorageObjectMapper objects;
    private final MinioClient minio;
    private final MinioConfig config;
    @Scheduled(fixedDelayString="${aio.life.server.attachment.collect-ms:3600000}",initialDelay=60000)
    public void execute() {
        String bucket = config.getBucketName();
        if (!ownsBucket(bucket)) return;
        locks.tryRun("attachment:collection:" + bucket, () -> {
            collection.expire();
            for (var object : objects.collectionCandidates(bucket)) {
                try {
                    collection.collect(bucket, object.getId());
                } catch (Exception e) {
                    log.warn("附件对象回收暂未完成 objectId={},cause={}", object.getId(), e.getClass().getSimpleName());
                }
            }
            scanOrphans(bucket);
        });
    }

    /** 桶的归属由部署时登记。启动临时数据库的实例不能替自己认领已有业务桶。 */
    private boolean ownsBucket(String bucket) {
        try {
            var marker = minio.statObject(StatObjectArgs.builder().bucket(bucket).object(OWNER_KEY).build());
            String owner = marker.userMetadata().get(OWNER_METADATA);
            if (owner != null && !owner.isBlank() && owner.equals(objects.collectionDatabaseId())) return true;
            log.warn("附件回收已跳过：桶归属与当前数据库不匹配 bucket={}", bucket);
        } catch (Exception e) {
            String reason = e instanceof ErrorResponseException minioError
                    ? minioError.errorResponse().code() : e.getClass().getSimpleName();
            log.warn("附件回收已跳过：无法验证桶归属 bucket={}, cause={}", bucket, reason);
        }
        return false;
    }

    private void scanOrphans(String bucket) {
        String cursorKey = SCAN_CURSOR + bucket;
        String cursor = redis.get(cursorKey);
        var request = ListObjectsArgs.builder().bucket(bucket).prefix("objects/").recursive(true)
                .maxKeys(SCAN_BATCH_SIZE);
        if (cursor != null && !cursor.isBlank()) request.startAfter(cursor);

        var cutoff = Instant.now().minus(Duration.ofDays(7));
        List<String> candidates = new ArrayList<>();
        try {
            var results = minio.listObjects(request.build()).iterator();
            int scanned = 0;
            while (scanned < SCAN_BATCH_SIZE && results.hasNext()) {
                var item = results.next().get();
                cursor = item.objectName();
                scanned++;
                if (!item.isDir() && item.lastModified().toInstant().isBefore(cutoff)) candidates.add(cursor);
            }
            if (!candidates.isEmpty()) {
                var registered = new HashSet<>(objects.findStoredKeys(bucket, candidates));
                for (String key : candidates) {
                    if (registered.contains(key)) continue;
                    try {
                        collection.collectOrphan(bucket, key);
                    } catch (Exception e) {
                        log.warn("孤立附件回收暂未完成 bucket={}, key={}, cause={}", bucket, key, e.getClass().getSimpleName());
                    }
                }
            }
            // 满批时保留进度。到达末尾后再从头开始，复查新出现和暂时失败的对象。
            if (scanned == SCAN_BATCH_SIZE) redis.set(cursorKey, cursor);
            else redis.delete(cursorKey);
        } catch (Exception e) {
            log.warn("孤立字节扫描暂未完成 cause={}", e.getClass().getSimpleName());
        }
    }
}
