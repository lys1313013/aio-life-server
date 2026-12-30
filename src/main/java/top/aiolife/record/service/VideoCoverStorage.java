package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.io.ByteArrayInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.function.Consumer;
import java.util.function.Function;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import top.aiolife.config.MinioConfig;
import top.aiolife.core.lock.StorageObjectLock;
import top.aiolife.core.util.FileContentPolicy;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.system.mapper.StorageObjectMapper;
import top.aiolife.system.pojo.entity.StorageObjectEntity;

/** 上传与远程导入共用内容锁，持有至事务完成。 */
@Service
@RequiredArgsConstructor
public class VideoCoverStorage {
    private final StorageObjectMapper objects;
    private final StorageObjectLock objectLock;
    private final MinioUtil minio;
    private final MinioConfig config;

    /** type 是上传或导入入口对同一字节的校验结果；普通非图片附件传 null。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public StorageObjectEntity store(byte[] bytes, Long owner, FileContentPolicy.ImageType type) {
        var upload = describe(bytes, type);
        objectLock.holdUntilTransactionCompletion(upload.bucket(), upload.key());
        var existing = findObject(upload);
        put(upload, bytes);
        return existing == null ? createObject(upload, owner) : existing;
    }

    record Upload(String bucket, String key, String hash, long size, FileContentPolicy.ImageType type) {}

    private Upload describe(byte[] bytes, FileContentPolicy.ImageType type) {
        if (bytes.length == 0 || bytes.length > FileContentPolicy.MAX_IMAGE_BYTES) {
            throw new IllegalArgumentException("文件必须为1字节至10MB");
        }
        String hash;
        try {
            hash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(bytes));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException(e);
        }
        String bucket = StringUtils.hasText(config.getBucketName()) ? config.getBucketName() : "aiolife";
        String key = "objects/" + hash.substring(0, 2) + "/" + hash + "." + (type == null ? "bin" : type.extension());
        return new Upload(bucket, key, hash, bytes.length, type);
    }

    /** 远程导入先写字节，再在调用方短事务中发布引用。对象锁跨越两步，防止管理员并发回收。 */
    void uploadRemote(byte[] bytes, FileContentPolicy.ImageType type, Consumer<Upload> commit) {
        var upload = describe(bytes, type);
        try (var lease = objectLock.acquire(upload.bucket(), upload.key())) {
            put(upload, bytes);
            commit.accept(upload);
        }
    }

    private void put(Upload upload, byte[] bytes) {
        String bucket = upload.bucket();
        String key = upload.key();
        var type = upload.type();
        // 先写入字节再发布数据库引用。事务回滚时保留字节，避免误删共享内容。
        if (!minio.objectExists(bucket, key)) {
            try {
                minio.putObject(
                        bucket,
                        key,
                        new ByteArrayInputStream(bytes),
                        bytes.length,
                        type == null ? "application/octet-stream" : type.contentType());
            } catch (Exception e) {
                throw new IllegalStateException("IMAGE_STORAGE_FAILED", e);
            }
        }
    }

    @Transactional(propagation = Propagation.MANDATORY)
    public StorageObjectEntity publish(Upload upload, Long owner) {
        var existing = findObject(upload);
        return existing == null ? createObject(upload, owner) : existing;
    }

    private StorageObjectEntity findObject(Upload upload) {
        var object = objects.selectOne(new LambdaQueryWrapper<StorageObjectEntity>()
                .eq(StorageObjectEntity::getBucket, upload.bucket())
                .eq(StorageObjectEntity::getContentHash, upload.hash()));
        if (object != null && object.getFileSize() != upload.size()) {
            throw new IllegalStateException("文件摘要记录不一致");
        }
        return object;
    }

    private StorageObjectEntity createObject(Upload upload, Long owner) {
        var type = upload.type();
        var object = new StorageObjectEntity();
        object.setBucket(upload.bucket());
        object.setObjectKey(upload.key());
        object.setContentHash(upload.hash());
        object.setFileSize(upload.size());
        object.setContentType(type == null ? "application/octet-stream" : type.contentType());
        if (type != null) {
            object.setImageWidth(type.width());
            object.setImageHeight(type.height());
        }
        object.fillCreateCommonField(owner);
        objects.insert(object);
        return object;
    }

    /** 来源就绪后才开启附件写入事务。 */
    @Transactional
    public <T> T withObject(long id, Function<StorageObjectEntity, T> action) {
        return action.apply(hold(id));
    }

    /** 已存在对象建立新引用前也必须持锁并重新读取，确认对象仍存在。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public StorageObjectEntity hold(long id) {
        var object = objects.selectById(id);
        if (object == null) {
            throw new IllegalArgumentException("文件对象不存在");
        }
        objectLock.holdUntilTransactionCompletion(object.getBucket(), object.getObjectKey());
        object = objects.lockPresent(id);
        if (object == null) {
            throw new IllegalArgumentException("文件对象已回收");
        }
        return object;
    }
}
