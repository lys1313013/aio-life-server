package top.aiolife.record.autotask;

import io.minio.ListObjectsArgs;
import io.minio.MinioClient;
import io.minio.Result;
import io.minio.StatObjectArgs;
import io.minio.StatObjectResponse;
import io.minio.messages.Item;
import java.io.IOException;
import java.time.ZonedDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.aiolife.config.MinioConfig;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.service.AttachmentCollectionService;
import top.aiolife.system.mapper.StorageObjectMapper;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class AttachmentCollectionTaskTest {
    private final AttachmentCollectionService collection = mock(AttachmentCollectionService.class);
    private final DistributedLockExecutor locks = mock(DistributedLockExecutor.class);
    private final RedisUtil redis = mock(RedisUtil.class);
    private final StorageObjectMapper objects = mock(StorageObjectMapper.class);
    private final MinioClient minio = mock(MinioClient.class);

    private AttachmentCollectionTask task() {
        var config = new MinioConfig();
        config.setBucketName("fixture");
        return new AttachmentCollectionTask(collection, locks, redis, objects, minio, config);
    }

    private void marker(Map<String, String> metadata) throws Exception {
        var marker = mock(StatObjectResponse.class);
        when(marker.userMetadata()).thenReturn(metadata);
        when(minio.statObject(any(StatObjectArgs.class))).thenReturn(marker);
    }

    @Test void 测试库误连业务桶时连过期和列举都不执行() throws Exception {
        marker(Map.of("database-id", "777/100/200"));
        when(objects.collectionDatabaseId()).thenReturn("888/100/200");
        task().execute();
        verifyNoInteractions(collection, locks, redis);
        verify(minio, never()).listObjects(any());
        verify(objects, never()).collectionCandidates(anyString());
    }

    @Test void 无归属标记或归属无法读取时不回收() throws Exception {
        marker(Map.of());
        task().execute();
        when(minio.statObject(any())).thenThrow(new IOException("unavailable"));
        task().execute();
        verifyNoInteractions(collection, locks, redis, objects);
        verify(minio, never()).listObjects(any());
    }

    @Test void 数据库身份查询出错时不回收() throws Exception {
        marker(Map.of("database-id", "777/100/200"));
        when(objects.collectionDatabaseId()).thenThrow(new IllegalStateException("unavailable"));
        task().execute();
        verifyNoInteractions(collection, locks, redis);
        verify(minio, never()).listObjects(any());
    }

    @Test void 从游标恢复并批量跳过已登记对象() throws Exception {
        marker(Map.of("database-id", "777/100/200"));
        when(objects.collectionDatabaseId()).thenReturn("777/100/200");
        when(locks.tryRun(eq("attachment:collection:fixture"), any())).thenAnswer(call -> {
            call.getArgument(1, Runnable.class).run();
            return true;
        });
        String cursorKey = "attachment:orphan-scan:cursor:fixture";
        when(redis.get(cursorKey)).thenReturn("objects/previous");
        var old = ZonedDateTime.now().minusDays(8);
        List<Result<Item>> results = new ArrayList<>();
        results.add(item("objects/registered", old));
        results.add(item("objects/orphan", old));
        for (int i = 2; i <= 1000; i++) results.add(item("objects/young-" + i, ZonedDateTime.now()));
        when(minio.listObjects(any())).thenReturn(results);
        when(objects.findStoredKeys("fixture", List.of("objects/registered", "objects/orphan")))
                .thenReturn(List.of("objects/registered"));

        task().execute();

        var markerRequest = ArgumentCaptor.forClass(StatObjectArgs.class);
        verify(minio).statObject(markerRequest.capture());
        assertEquals("fixture", markerRequest.getValue().bucket());
        assertEquals(".aio-life/attachment-collection-owner", markerRequest.getValue().object());
        verify(objects).collectionCandidates("fixture");

        var request = ArgumentCaptor.forClass(ListObjectsArgs.class);
        verify(minio).listObjects(request.capture());
        assertEquals("objects/previous", request.getValue().startAfter());
        assertEquals(1000, request.getValue().maxKeys());
        verify(collection).collectOrphan("fixture", "objects/orphan");
        verify(collection, never()).collectOrphan("fixture", "objects/registered");
        verify(redis).set(cursorKey, "objects/young-999");
    }

    private Result<Item> item(String key, ZonedDateTime modifiedAt) {
        var item = mock(Item.class);
        when(item.objectName()).thenReturn(key);
        when(item.lastModified()).thenReturn(modifiedAt);
        return new Result<>(item);
    }
}
