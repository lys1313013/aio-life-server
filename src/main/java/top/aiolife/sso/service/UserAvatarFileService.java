package top.aiolife.sso.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.record.mapper.IAttachmentMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.service.VideoCoverStorage;

/** 用户头像保存为 file.biz_type='avatar' 且 biz_id=用户ID 的单条关联，不在用户表保存文件引用。 */
@Service
@RequiredArgsConstructor
public class UserAvatarFileService {
    private static final String BIZ_TYPE = "avatar";
    private static final Set<String> IMAGE_TYPES =
            Set.of("image/jpeg", "image/png", "image/gif", "image/webp", "image/bmp");
    private final IAttachmentMapper files;
    private final MinioUtil minio;
    private final VideoCoverStorage storage;

    /** 当前头像；URL 由当前服务配置生成，不读取历史头像列。 */
    public Avatar current(long userId) {
        return render(source(userId));
    }

    /** 共享缓存只保存文件信息，URL 随当前实例的服务地址生成。 */
    AvatarSource source(long userId) {
        AttachmentEntity file = files.selectOne(new LambdaQueryWrapper<AttachmentEntity>()
                .eq(AttachmentEntity::getBizType, BIZ_TYPE)
                .eq(AttachmentEntity::getBizId, userId)
                .eq(AttachmentEntity::getUserId, userId));
        if (file != null) {
            file = files.selectWithObject(file.getId());
        }
        if (!isAvatar(file, userId)) {
            return null;
        }
        return new AvatarSource(file.getFileKey(), file.getHashValue(), file.getFileType());
    }

    public Avatar render(AvatarSource source) {
        if (source == null) {
            return new Avatar(null, null);
        }
        return new Avatar(source.fileId(), minio.getPublicImageUrl(source.hash(), source.contentType()));
    }

    /** 用户列表只返回本页用户本人已绑定并公开的头像地址。 */
    public Map<Long, String> publicUrls(Collection<Long> userIds) {
        if (userIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, String> urls = new HashMap<>();
        for (AttachmentEntity file : files.selectWithObjectByBiz(BIZ_TYPE, userIds)) {
            Long userId = file.getBizId();
            if (!isAvatar(file, userId) || !Objects.equals(file.getIsPublic(), 1)) {
                continue;
            }
            String url = minio.getPublicImageUrl(file.getHashValue(), file.getFileType());
            if (url != null) {
                urls.put(userId, url);
            }
        }
        return urls;
    }

    /** null 或空白清除当前头像；替换只解除旧关联，不删除存储对象。 */
    @Transactional(rollbackFor = Exception.class)
    public void replace(long userId, String fileId) {
        String selected = fileId == null ? null : fileId;
        if (selected != null) {
            validateForBinding(userId, selected);
        }
        files.update(
                null,
                new LambdaUpdateWrapper<AttachmentEntity>()
                        .eq(AttachmentEntity::getBizType, BIZ_TYPE)
                        .eq(AttachmentEntity::getBizId, userId)
                        .eq(AttachmentEntity::getUserId, userId)
                        .ne(selected != null, AttachmentEntity::getFileKey, selected)
                        .set(AttachmentEntity::getBizId, null)
                        .set(AttachmentEntity::getIsPublic, 0)
                        .set(AttachmentEntity::getUpdateUser, userId)
                        .set(AttachmentEntity::getUpdateTime, LocalDateTime.now()));
        if (selected != null) {
            files.update(
                    null,
                    new LambdaUpdateWrapper<AttachmentEntity>()
                            .eq(AttachmentEntity::getFileKey, selected)
                            .eq(AttachmentEntity::getUserId, userId)
                            .set(AttachmentEntity::getBizId, userId)
                            .set(AttachmentEntity::getIsPublic, 1)
                            .set(AttachmentEntity::getUpdateUser, userId)
                            .set(AttachmentEntity::getUpdateTime, LocalDateTime.now()));
        }
    }

    /** 在用户保存事务中锁定文件，阻止绑定检查与文件删除之间的竞态。 */
    public void validateForBinding(Long userId, String fileId) {
        if (fileId == null) {
            return;
        }
        if (userId == null || !AttachmentKey.isValid(fileId)) {
            throw new IllegalArgumentException("头像文件 ID 无效");
        }
        AttachmentEntity file = files.selectForBindingByKey(fileId);
        if (!isAvatar(file, userId)) {
            throw new IllegalArgumentException("头像文件不存在、不可用或不属于该用户");
        }
        storage.hold(file.getStorageObjectId());
        if (file.getBizId() != null && !Objects.equals(file.getBizId(), userId)) {
            throw new IllegalArgumentException("头像文件已绑定其他用户");
        }
    }

    private boolean isAvatar(AttachmentEntity file, Long userId) {
        return file != null
                && Objects.equals(file.getIsDeleted(), 0)
                && userId != null
                && userId.equals(file.getUserId())
                && BIZ_TYPE.equals(file.getBizType())
                && IMAGE_TYPES.contains(file.getFileType() == null ? "" : file.getFileType());
    }

    public record AvatarSource(String fileId, String hash, String contentType) {}

    public record Avatar(String fileId, String url) {}
}
