package top.aiolife.record.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.mapper.IEventRecordMapper;
import top.aiolife.record.pojo.entity.AttachmentEntity;
import top.aiolife.record.pojo.entity.EventRecordEntity;
import top.aiolife.record.pojo.req.EventRecordUpdateReq;

/** 活动记录的持久化、所有权校验和附件事务。 */
@Service
@RequiredArgsConstructor
public class EventRecordService {

    private static final String BIZ_TYPE = "event_record";

    private final IEventRecordMapper eventRecordMapper;
    private final IAttachmentService fileService;

    public PageResp<EventRecordEntity> list(long userId, long page, long pageSize) {
        try {
            PaginationRequest.validate(page, pageSize, PaginationRequest.MAX_PAGE_SIZE);
        } catch (IllegalArgumentException exception) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, exception.getMessage(), exception);
        }
        var result = eventRecordMapper.selectPage(
                new Page<EventRecordEntity>(page, pageSize),
                new LambdaQueryWrapper<EventRecordEntity>()
                        .eq(EventRecordEntity::getUserId, userId)
                        .orderByDesc(EventRecordEntity::getEventDate, EventRecordEntity::getId));
        var records = result.getRecords();
        if (records != null && !records.isEmpty()) {
            var filesById = fileService.getByBizIds(
                    userId,
                    BIZ_TYPE,
                    records.stream().map(EventRecordEntity::getId).toList());
            records.forEach(record -> record.setFiles(filesById.getOrDefault(record.getId(), List.of())));
        }
        return PageResp.of(records, result.getTotal());
    }

    @Transactional(rollbackFor = Exception.class)
    public EventRecordEntity create(EventRecordEntity entity, long userId) {
        entity.setId(null);
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        eventRecordMapper.insert(entity);
        syncFiles(entity, userId);
        return entity;
    }

    @Transactional(rollbackFor = Exception.class)
    public EventRecordEntity update(EventRecordUpdateReq request, long userId) {
        var entity = RecordApiConvertor.INSTANCE.fromEventRecordUpdateReq(request);
        entity.setUserId(null);
        entity.setCreateUser(null);
        entity.setCreateTime(null);
        entity.fillUpdateCommonField(userId);
        var wrapper = new LambdaUpdateWrapper<EventRecordEntity>()
                .eq(EventRecordEntity::getId, entity.getId())
                .eq(EventRecordEntity::getUserId, userId)
                .set(
                        request.hasField("participants") && request.getParticipants() == null,
                        EventRecordEntity::getParticipants,
                        null)
                .set(
                        request.hasField("seatInfo") && request.getSeatInfo() == null,
                        EventRecordEntity::getSeatInfo,
                        null)
                .set(
                        request.hasField("durationMinutes") && request.getDurationMinutes() == null,
                        EventRecordEntity::getDurationMinutes,
                        null)
                .set(request.hasField("rating") && request.getRating() == null, EventRecordEntity::getRating, null)
                .set(request.hasField("review") && request.getReview() == null, EventRecordEntity::getReview, null)
                .set(
                        request.hasField("purchasePlatform") && request.getPurchasePlatform() == null,
                        EventRecordEntity::getPurchasePlatform,
                        null)
                .set(
                        request.hasField("orderNumber") && request.getOrderNumber() == null,
                        EventRecordEntity::getOrderNumber,
                        null);
        if (eventRecordMapper.update(entity, wrapper) == 0) {
            throw new IllegalArgumentException("活动记录不存在或无权操作");
        }
        syncFiles(entity, userId);
        var saved = eventRecordMapper.selectOne(new LambdaQueryWrapper<EventRecordEntity>()
                .eq(EventRecordEntity::getId, entity.getId())
                .eq(EventRecordEntity::getUserId, userId));
        if (saved != null) {
            saved.setFiles(fileService
                    .getByBizIds(userId, BIZ_TYPE, List.of(saved.getId()))
                    .getOrDefault(saved.getId(), List.of()));
        }
        return saved;
    }

    @Transactional(rollbackFor = Exception.class)
    public boolean delete(long id, long userId) {
        boolean deleted = eventRecordMapper.delete(new LambdaQueryWrapper<EventRecordEntity>()
                        .eq(EventRecordEntity::getId, id)
                        .eq(EventRecordEntity::getUserId, userId))
                > 0;
        if (deleted) {
            fileService.update(new LambdaUpdateWrapper<AttachmentEntity>()
                    .eq(AttachmentEntity::getUserId, userId)
                    .eq(AttachmentEntity::getBizType, BIZ_TYPE)
                    .eq(AttachmentEntity::getBizId, id)
                    .set(AttachmentEntity::getIsDeleted, 1)
                    .set(AttachmentEntity::getIsPublic, 0)
                    .set(AttachmentEntity::getUpdateUser, userId)
                    .set(AttachmentEntity::getUpdateTime, LocalDateTime.now()));
        }
        return deleted;
    }

    // 未传保留附件，空列表解除关联；附件实体本身不删除。
    private void syncFiles(EventRecordEntity entity, long userId) {
        if (entity.getFileIds() == null) {
            return;
        }
        List<String> fileIds = entity.getFileIds().stream().distinct().toList();
        if (!fileIds.isEmpty()) {
            List<AttachmentEntity> ownedFiles = fileService.list(new LambdaQueryWrapper<AttachmentEntity>()
                    .in(AttachmentEntity::getFileKey, fileIds)
                    .eq(AttachmentEntity::getUserId, userId));
            if (ownedFiles.size() != fileIds.size()) {
                throw new IllegalArgumentException("附件不存在或无权操作");
            }
        }
        var removedFiles = new LambdaUpdateWrapper<AttachmentEntity>()
                .eq(AttachmentEntity::getBizType, BIZ_TYPE)
                .eq(AttachmentEntity::getBizId, entity.getId())
                .eq(AttachmentEntity::getUserId, userId)
                .notIn(!fileIds.isEmpty(), AttachmentEntity::getFileKey, fileIds)
                .set(AttachmentEntity::getBizId, null)
                .set(AttachmentEntity::getUpdateUser, userId)
                .set(AttachmentEntity::getUpdateTime, LocalDateTime.now());
        fileService.update(removedFiles);
        fileService.bindBizId(fileIds, BIZ_TYPE, entity.getId());
    }
}
