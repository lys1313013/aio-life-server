package top.aiolife.feedback.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.CommonQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.feedback.mapper.FeedbackCommentMapper;
import top.aiolife.feedback.mapper.FeedbackMapper;
import top.aiolife.feedback.pojo.entity.FeedbackCommentEntity;
import top.aiolife.feedback.pojo.entity.FeedbackEntity;
import top.aiolife.feedback.pojo.enums.FeedbackRoleType;
import top.aiolife.feedback.pojo.enums.FeedbackStatus;
import top.aiolife.feedback.pojo.query.FeedbackAdminQuery;
import top.aiolife.feedback.pojo.req.FeedbackBatchReq;
import top.aiolife.feedback.pojo.req.FeedbackCommentCreateReq;
import top.aiolife.feedback.pojo.req.FeedbackCreateReq;
import top.aiolife.feedback.pojo.req.FeedbackStatusUpdateReq;
import top.aiolife.feedback.pojo.vo.AdminUserVO;
import top.aiolife.feedback.pojo.vo.FeedbackCommentVO;
import top.aiolife.feedback.pojo.vo.FeedbackDetailVO;
import top.aiolife.feedback.pojo.vo.FeedbackVO;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.feedback.service.IFeedbackService;
import top.aiolife.record.notification.SystemNotificationSender;
import top.aiolife.record.pojo.vo.AttachmentVO;
import top.aiolife.record.service.IAttachmentService;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;

/**
 * 反馈服务实现
 *
 * @author Ethan
 * @date 2026/07/19
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FeedbackServiceImpl implements IFeedbackService {

    private static final DateTimeFormatter FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");
    private static final int SUMMARY_LENGTH = 80;
    private static final String BIZ_TYPE_FEEDBACK = "feedback";
    private static final String BIZ_TYPE_COMMENT = "feedback_comment";

    private final FeedbackMapper feedbackMapper;
    private final FeedbackCommentMapper commentMapper;
    private final IAttachmentService fileService;
    private final FeedbackRecipients recipients;
    private final SystemNotificationSender notificationSender;
    private final UserMapper userMapper;

    // ========================= 用户侧 =========================

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackVO create(long userId, FeedbackCreateReq req) {
        FeedbackEntity entity = new FeedbackEntity();
        entity.setUserId(userId);
        entity.setTitle(req.getTitle());
        entity.setContent(req.getContent());
        entity.setFeedbackType(req.getFeedbackType());
        entity.setStatus(FeedbackStatus.PENDING.name());
        entity.setPriority(req.getPriority() != null ? req.getPriority() : "MEDIUM");
        entity.fillCreateCommonField(userId);
        feedbackMapper.insert(entity);

        // 绑定附件
        if (req.getFileIds() != null && !req.getFileIds().isEmpty()) {
            fileService.bindBizId(req.getFileIds(), BIZ_TYPE_FEEDBACK, entity.getId());
        }

        // 通知管理员
        notifyAdmins(userId, entity.getTitle());

        return toListViews(List.of(entity)).getFirst();
    }

    @Override
    public PageResp<FeedbackVO> listMy(long userId, CommonQuery<FeedbackAdminQuery> query) {
        return listPage(query, userId);
    }

    private PageResp<FeedbackVO> listPage(CommonQuery<FeedbackAdminQuery> query, Long owner) {
        var wrapper = new LambdaQueryWrapper<FeedbackEntity>()
                .eq(owner != null, FeedbackEntity::getUserId, owner)
                .eq(FeedbackEntity::getIsDeleted, 0);
        applyCommonFilters(wrapper, query.getCondition());
        QueryOrder.descNullsLast(wrapper, FeedbackEntity::getCreateTime, FeedbackEntity::getId);
        var page = feedbackMapper.selectPage(new Page<>(query.getPage(), query.getPageSize()), wrapper);
        return PageResp.of(toListViews(page.getRecords()), page.getTotal());
    }

    @Override
    public FeedbackDetailVO getMyDetail(long userId, long feedbackId) {
        FeedbackEntity entity = feedbackMapper.selectById(feedbackId);
        if (entity == null || entity.getIsDeleted() == 1 || !entity.getUserId().equals(userId)) {
            throw new IllegalArgumentException("反馈不存在");
        }
        return toDetailVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackCommentVO addComment(long userId, long feedbackId, FeedbackCommentCreateReq req) {
        FeedbackEntity feedback = loadMyFeedback(userId, feedbackId);

        FeedbackCommentEntity comment = new FeedbackCommentEntity();
        comment.setFeedbackId(feedbackId);
        comment.setUserId(userId);
        comment.setRoleType(FeedbackRoleType.USER.name());
        comment.setContent(req.getContent());
        comment.fillCreateCommonField(userId);
        commentMapper.insert(comment);

        if (req.getFileIds() != null && !req.getFileIds().isEmpty()) {
            fileService.bindBizId(req.getFileIds(), BIZ_TYPE_COMMENT, comment.getId());
        }

        // 通知管理员
        notifyAdmins(userId, feedback.getTitle());

        return toCommentViews(List.of(comment)).getFirst();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void cancelMy(long userId, long feedbackId) {
        FeedbackEntity entity = loadMyFeedback(userId, feedbackId);
        if (!FeedbackStatus.PENDING.name().equals(entity.getStatus())) {
            throw new IllegalStateException("只有待处理状态的反馈可以撤销");
        }
        LambdaUpdateWrapper<FeedbackEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(FeedbackEntity::getId, feedbackId)
                .set(FeedbackEntity::getIsDeleted, 1)
                .set(FeedbackEntity::getUpdateTime, LocalDateTime.now())
                .set(FeedbackEntity::getUpdateUser, userId);
        feedbackMapper.update(null, wrapper);
    }

    // ========================= 管理员侧 =========================

    @Override
    public PageResp<FeedbackVO> listAdmin(CommonQuery<FeedbackAdminQuery> query) {
        return listPage(query, null);
    }

    @Override
    public FeedbackDetailVO getAdminDetail(long feedbackId) {
        FeedbackEntity entity = feedbackMapper.selectById(feedbackId);
        if (entity == null || entity.getIsDeleted() == 1) {
            throw new IllegalArgumentException("反馈不存在");
        }
        return toDetailVO(entity);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackCommentVO adminReply(long adminId, long feedbackId, FeedbackCommentCreateReq req) {
        FeedbackEntity feedback = loadFeedback(feedbackId);

        FeedbackCommentEntity comment = new FeedbackCommentEntity();
        comment.setFeedbackId(feedbackId);
        comment.setUserId(adminId);
        comment.setRoleType(FeedbackRoleType.ADMIN.name());
        comment.setContent(req.getContent());
        comment.fillCreateCommonField(adminId);
        commentMapper.insert(comment);

        if (req.getFileIds() != null && !req.getFileIds().isEmpty()) {
            fileService.bindBizId(req.getFileIds(), BIZ_TYPE_COMMENT, comment.getId());
        }

        // 通知反馈人
        notifyUser(feedback.getUserId(), feedback.getTitle());

        return toCommentViews(List.of(comment)).getFirst();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public FeedbackVO adminUpdateStatus(long adminId, long feedbackId, FeedbackStatusUpdateReq req) {
        requireStatus(req.getStatus());
        FeedbackEntity feedback = loadFeedback(feedbackId);

        LambdaUpdateWrapper<FeedbackEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.eq(FeedbackEntity::getId, feedbackId)
                .set(FeedbackEntity::getStatus, req.getStatus())
                .set(FeedbackEntity::getUpdateTime, LocalDateTime.now())
                .set(FeedbackEntity::getUpdateUser, adminId);
        feedbackMapper.update(null, wrapper);

        feedback.setStatus(req.getStatus());

        // 通知反馈人
        notifyUser(feedback.getUserId(), feedback.getTitle());

        return toListViews(List.of(feedback)).getFirst();
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void adminBatch(long adminId, FeedbackBatchReq req) {
        if (req.getIdList() == null
                || req.getIdList().isEmpty()
                || req.getIdList().stream().anyMatch(id -> id == null)) {
            throw new IllegalArgumentException("请选择反馈");
        }
        String newStatus = "CLOSE".equals(req.getAction()) ? FeedbackStatus.CLOSED.name() : req.getAction();
        requireStatus(newStatus);

        LambdaUpdateWrapper<FeedbackEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.in(FeedbackEntity::getId, req.getIdList())
                .eq(FeedbackEntity::getIsDeleted, 0)
                .set(FeedbackEntity::getStatus, newStatus)
                .set(FeedbackEntity::getUpdateTime, LocalDateTime.now())
                .set(FeedbackEntity::getUpdateUser, adminId);
        feedbackMapper.update(null, wrapper);
    }

    private void requireStatus(String status) {
        for (FeedbackStatus value : FeedbackStatus.values()) {
            if (value.name().equals(status)) {
                return;
            }
        }
        throw new IllegalArgumentException("反馈状态无效");
    }

    @Override
    public List<AdminUserVO> listAdminUsers() {
        return recipients.candidates().stream()
                .map(user -> {
                    AdminUserVO vo = new AdminUserVO();
                    vo.setId(String.valueOf(user.getId()));
                    vo.setUsername(user.getUsername());
                    vo.setNickname(user.getNickname());
                    return vo;
                })
                .toList();
    }

    /** 新反馈和追加评论只发送给名单中的现任管理员，跳过提交人。 */
    private void notifyAdmins(long fromUserId, String feedbackTitle) {
        try {
            List<UserEntity> admins = recipients.current();
            if (admins.isEmpty()) {
                return;
            }
            String title = "新反馈通知：" + feedbackTitle;
            String content = userNames(List.of(fromUserId)).getOrDefault(fromUserId, "未知用户") + " 提交了新的反馈，请及时查看。";
            for (UserEntity admin : admins) {
                long adminId = admin.getId();
                if (adminId == fromUserId) {
                    continue;
                }
                try {
                    notificationSender.send(admin, title, content, content);
                } catch (Exception e) {
                    log.warn("通知管理员 {} 失败", adminId, e);
                }
            }
        } catch (Exception e) {
            log.warn("获取通知管理员列表失败", e);
        }
    }

    /**
     * 通知反馈人：管理员已回复 / 状态已变更
     */
    private void notifyUser(long userId, String feedbackTitle) {
        try {
            UserEntity user = userMapper.selectById(userId);
            if (user == null || user.getIsDeleted() != 0) {
                return;
            }
            String title = "反馈回复通知：" + feedbackTitle;
            String content = "您的反馈「" + feedbackTitle + "」有了新的回复，请查看。";
            notificationSender.send(user, title, content, content);
        } catch (Exception e) {
            log.warn("通知用户 {} 失败", userId, e);
        }
    }

    // ========================= 私有辅助 =========================

    private FeedbackEntity loadMyFeedback(long userId, long feedbackId) {
        FeedbackEntity entity = feedbackMapper.selectById(feedbackId);
        if (entity == null || entity.getIsDeleted() == 1 || !entity.getUserId().equals(userId)) {
            throw new IllegalArgumentException("反馈不存在");
        }
        return entity;
    }

    private FeedbackEntity loadFeedback(long feedbackId) {
        FeedbackEntity entity = feedbackMapper.selectById(feedbackId);
        if (entity == null || entity.getIsDeleted() == 1) {
            throw new IllegalArgumentException("反馈不存在");
        }
        return entity;
    }

    private void applyCommonFilters(LambdaQueryWrapper<FeedbackEntity> wrapper, FeedbackAdminQuery condition) {
        if (condition == null) {
            return;
        }
        if (StringUtils.hasText(condition.getStatus())) {
            wrapper.eq(FeedbackEntity::getStatus, condition.getStatus());
        }
        if (StringUtils.hasText(condition.getFeedbackType())) {
            wrapper.eq(FeedbackEntity::getFeedbackType, condition.getFeedbackType());
        }
        if (condition.getUserId() != null) {
            wrapper.eq(FeedbackEntity::getUserId, condition.getUserId());
        }
        if (StringUtils.hasText(condition.getKeyword())) {
            wrapper.and(w ->
                    IlikeQuery.anyOf(w, condition.getKeyword(), FeedbackEntity::getTitle, FeedbackEntity::getContent));
        }
        if (StringUtils.hasText(condition.getStartTime())) {
            wrapper.ge(FeedbackEntity::getCreateTime, condition.getStartTime());
        }
        if (StringUtils.hasText(condition.getEndTime())) {
            wrapper.le(FeedbackEntity::getCreateTime, condition.getEndTime());
        }
    }

    private List<FeedbackVO> toListViews(List<FeedbackEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        var owners = rows.stream().collect(Collectors.toMap(FeedbackEntity::getId, FeedbackEntity::getUserId));
        var names = userNames(owners.values());
        var files = fileService.getFilesByOwners(BIZ_TYPE_FEEDBACK, owners);
        var counts = new HashMap<Long, Integer>();
        for (var count : commentMapper.countByFeedbackIds(owners.keySet())) {
            counts.put(count.feedbackId(), Math.toIntExact(count.amount()));
        }
        return rows.stream()
                .map(entity -> {
                    var vo = new FeedbackVO();
                    fillFeedback(vo, entity, names, files, counts.getOrDefault(entity.getId(), 0));
                    return vo;
                })
                .toList();
    }

    private void fillFeedback(
            FeedbackVO vo,
            FeedbackEntity entity,
            Map<Long, String> names,
            Map<Long, List<AttachmentVO>> files,
            int commentCount) {
        vo.setId(String.valueOf(entity.getId()));
        vo.setUserId(entity.getUserId());
        vo.setUserName(names.getOrDefault(entity.getUserId(), "未知用户"));
        vo.setTitle(entity.getTitle());
        vo.setSummary(truncate(entity.getContent(), SUMMARY_LENGTH));
        vo.setFeedbackType(entity.getFeedbackType());
        vo.setStatus(entity.getStatus());
        vo.setPriority(entity.getPriority());
        vo.setFiles(files.getOrDefault(entity.getId(), List.of()));
        vo.setCommentCount(commentCount);
        vo.setCreateTime(
                entity.getCreateTime() == null ? null : entity.getCreateTime().format(FORMATTER));
        vo.setUpdateTime(
                entity.getUpdateTime() == null ? null : entity.getUpdateTime().format(FORMATTER));
    }

    private FeedbackDetailVO toDetailVO(FeedbackEntity entity) {
        var cw = new LambdaQueryWrapper<FeedbackCommentEntity>()
                .eq(FeedbackCommentEntity::getFeedbackId, entity.getId())
                .eq(FeedbackCommentEntity::getIsDeleted, 0);
        QueryOrder.ascNullsFirst(cw, FeedbackCommentEntity::getCreateTime, FeedbackCommentEntity::getId);
        var comments = commentMapper.selectList(cw);
        var vo = new FeedbackDetailVO();
        var files = fileService.getByBizIds(entity.getUserId(), BIZ_TYPE_FEEDBACK, List.of(entity.getId()));
        fillFeedback(vo, entity, userNames(List.of(entity.getUserId())), files, comments.size());
        vo.setContent(entity.getContent());
        vo.setComments(toCommentViews(comments));
        return vo;
    }

    private List<FeedbackCommentVO> toCommentViews(List<FeedbackCommentEntity> comments) {
        if (comments.isEmpty()) {
            return List.of();
        }
        var owners = comments.stream()
                .collect(Collectors.toMap(FeedbackCommentEntity::getId, FeedbackCommentEntity::getUserId));
        var names = userNames(owners.values());
        var files = fileService.getFilesByOwners(BIZ_TYPE_COMMENT, owners);
        return comments.stream()
                .map(comment -> {
                    var vo = new FeedbackCommentVO();
                    vo.setId(String.valueOf(comment.getId()));
                    vo.setUserId(comment.getUserId());
                    vo.setUserName(names.getOrDefault(comment.getUserId(), "未知用户"));
                    vo.setRoleType(comment.getRoleType());
                    vo.setContent(comment.getContent());
                    vo.setFiles(files.getOrDefault(comment.getId(), List.of()));
                    vo.setCreateTime(
                            comment.getCreateTime() == null
                                    ? null
                                    : comment.getCreateTime().format(FORMATTER));
                    return vo;
                })
                .toList();
    }

    private Map<Long, String> userNames(Collection<Long> ids) {
        var names = new HashMap<Long, String>();
        var query = new LambdaQueryWrapper<UserEntity>()
                .select(UserEntity::getId, UserEntity::getNickname, UserEntity::getUsername)
                .in(UserEntity::getId, ids.stream().distinct().toList());
        for (var user : userMapper.selectList(query)) {
            names.put(user.getId(), StringUtils.hasText(user.getNickname()) ? user.getNickname() : user.getUsername());
        }
        return names;
    }

    private String truncate(String text, int maxLen) {
        if (!StringUtils.hasText(text)) {
            return "";
        }
        // 去除 Markdown 标记和换行
        String clean =
                text.replaceAll("[#*`>\\-\\n\\r]", " ").replaceAll("\\s+", " ").trim();
        if (clean.length() <= maxLen) {
            return clean;
        }
        return clean.substring(0, maxLen) + "...";
    }
}
