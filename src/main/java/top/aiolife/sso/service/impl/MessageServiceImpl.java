package top.aiolife.sso.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import top.aiolife.core.query.PaginationRequest;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.MinioUtil;
import top.aiolife.sso.mapper.MessageMapper;
import top.aiolife.sso.pojo.entity.MessageEntity;
import top.aiolife.sso.pojo.vo.MessageConversationVO;
import top.aiolife.sso.service.IMessageService;

@Service
@RequiredArgsConstructor
public class MessageServiceImpl extends ServiceImpl<MessageMapper, MessageEntity> implements IMessageService {

    private final MinioUtil minio;

    private static final int USER_PAGE_MAX = 50;
    private static final int ADMIN_PAGE_MAX = PaginationRequest.MAX_PAGE_SIZE;

    @Override
    public PageResp<MessageConversationVO> conversations(
            long userId, int page, int pageSize, boolean unreadOnly, String keyword) {
        requirePagination(page, pageSize, USER_PAGE_MAX);
        var rows = baseMapper.conversations(
                userId, pageSize, (page - 1L) * pageSize, unreadOnly, keyword == null ? "" : keyword.strip());
        rows.forEach(row -> row.setAvatarUrl(minio.getPublicImageUrl(row.getAvatarHash(), row.getAvatarContentType())));
        return new PageResp<>(rows, null);
    }

    @Override
    public List<MessageEntity> conversation(long userId, Long peer, Long beforeId, Long afterId, int pageSize) {
        requirePagination(1, pageSize, USER_PAGE_MAX);
        if (beforeId != null && afterId != null) {
            throw new IllegalArgumentException("不能同时指定 beforeId 和 afterId");
        }
        if (peer != null) {
            return baseMapper.privateHistory(userId, peer, beforeId, afterId, pageSize);
        }
        return this.page(
                        new Page<MessageEntity>(1, pageSize, false),
                        receivedMessages(userId)
                                .eq(MessageEntity::getType, 0)
                                .isNull(MessageEntity::getSenderId)
                                .lt(beforeId != null, MessageEntity::getId, beforeId)
                                .gt(afterId != null, MessageEntity::getId, afterId)
                                .orderBy(true, afterId != null, MessageEntity::getId))
                .getRecords();
    }

    private LambdaQueryWrapper<MessageEntity> receivedMessages(long userId) {
        return new LambdaQueryWrapper<MessageEntity>()
                .eq(MessageEntity::getReceiverId, userId)
                .eq(MessageEntity::getReceiverHidden, false);
    }

    /** 每个方向仅检查本人对应的删除标志。 */
    private LambdaQueryWrapper<MessageEntity> visibleMessages(long userId) {
        return new LambdaQueryWrapper<MessageEntity>()
                .and(pair -> pair.nested(sent ->
                                sent.eq(MessageEntity::getSenderId, userId).eq(MessageEntity::getSenderHidden, false))
                        .or(received -> received.eq(MessageEntity::getReceiverId, userId)
                                .eq(MessageEntity::getReceiverHidden, false)));
    }

    private LambdaUpdateWrapper<MessageEntity> markReceivedRead(long userId) {
        return new LambdaUpdateWrapper<MessageEntity>()
                .eq(MessageEntity::getReceiverId, userId)
                .eq(MessageEntity::getReceiverHidden, false)
                .eq(MessageEntity::getIsRead, false)
                .set(MessageEntity::getIsRead, true)
                .set(MessageEntity::getUpdateTime, LocalDateTime.now())
                .set(MessageEntity::getUpdateUser, userId);
    }

    @Override
    public void markConversationRead(long userId, Long peer, Long throughId) {
        this.update(markReceivedRead(userId)
                .le(throughId != null, MessageEntity::getId, throughId)
                .eq(MessageEntity::getType, peer == null ? 0 : 1)
                .eq(peer != null, MessageEntity::getSenderId, peer));
    }

    @Override
    public void deleteConversation(long userId, Long peer) {
        if (peer == null) {
            baseMapper.hideSystemMessages(userId);
        } else {
            baseMapper.hideConversation(userId, peer);
        }
    }

    @Override
    public List<MessageEntity> listByUserId(Long userId, Boolean isRead) {
        return this.list(userMessageQuery(userId, isRead));
    }

    @Override
    public IPage<MessageEntity> pageByUserId(Long userId, Boolean isRead, long current, long size) {
        return this.page(new Page<>(current, size), userMessageQuery(userId, isRead));
    }

    @Override
    public PageResp<MessageEntity> pageForUser(long userId, Boolean isRead, Integer page, Integer pageSize) {
        requirePagination(page, pageSize, USER_PAGE_MAX);
        Page<MessageEntity> result = this.page(new Page<>(page, pageSize), userMessageQuery(userId, isRead));
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    private LambdaQueryWrapper<MessageEntity> userMessageQuery(Long userId, Boolean isRead) {
        // 未读通知仅统计本人收到的消息，其他筛选同时保留本人发出的消息。
        var wrapper = Boolean.FALSE.equals(isRead) ? receivedMessages(userId) : visibleMessages(userId);
        wrapper.eq(isRead != null, MessageEntity::getIsRead, isRead);
        return QueryOrder.descNullsLast(wrapper, MessageEntity::getCreateTime).orderByDesc(MessageEntity::getId);
    }

    @Override
    public void markAsRead(Long messageId, Long userId) {
        this.update(markReceivedRead(userId).eq(MessageEntity::getId, messageId));
    }

    @Override
    public void markAllAsRead(Long userId) {
        this.update(markReceivedRead(userId));
    }

    @Override
    public long getUnreadCount(Long userId) {
        return this.count(receivedMessages(userId).eq(MessageEntity::getIsRead, false));
    }

    @Override
    public MessageEntity createMessage(MessageEntity message) {
        message.setIsRead(false);
        message.setCreateTime(LocalDateTime.now());
        message.setUpdateTime(LocalDateTime.now());
        this.save(message);
        return message;
    }

    @Override
    public MessageEntity createForUser(long userId, MessageEntity message) {
        message.setType(1);
        message.setCreateUser(userId);
        message.setUpdateUser(userId);
        message.setSenderId(userId);
        return createMessage(message);
    }

    @Override
    public MessageEntity createByAdmin(long adminId, MessageEntity message) {
        // 管理员发送的系统通知没有发送用户，管理员身份保留在创建人
        boolean systemNotice = Integer.valueOf(0).equals(message.getType());
        message.setCreateUser(adminId);
        message.setUpdateUser(adminId);
        message.setSenderId(systemNotice ? null : adminId);
        return createMessage(message);
    }

    @Override
    public IPage<MessageEntity> adminList(Long current, Long size, Long userId) {
        Page<MessageEntity> page = new Page<>(current, size);
        LambdaQueryWrapper<MessageEntity> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            // 管理员查询时，查询该用户参与的所有消息（发送或接收）
            wrapper.and(w -> w.eq(MessageEntity::getReceiverId, userId).or().eq(MessageEntity::getSenderId, userId));
        }
        return this.page(page, QueryOrder.descNullsLast(wrapper, MessageEntity::getCreateTime));
    }

    @Override
    public PageResp<MessageEntity> adminPage(Integer page, Integer size, Long userId) {
        requirePagination(page, size, ADMIN_PAGE_MAX);
        Page<MessageEntity> result = this.page(new Page<>(page, size), adminQuery(userId));
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    private void requirePagination(Integer page, Integer size, int maximum) {
        if (page == null || size == null) {
            throw new IllegalArgumentException("分页参数不能为空");
        }
        PaginationRequest.validate(page, size, maximum);
    }

    private LambdaQueryWrapper<MessageEntity> adminQuery(Long userId) {
        LambdaQueryWrapper<MessageEntity> wrapper = new LambdaQueryWrapper<>();
        if (userId != null) {
            wrapper.and(w -> w.eq(MessageEntity::getReceiverId, userId).or().eq(MessageEntity::getSenderId, userId));
        }
        return QueryOrder.descNullsLast(wrapper, MessageEntity::getCreateTime);
    }

    @Override
    public void adminDelete(Long messageId) {
        this.removeById(messageId);
    }

    @Override
    public void deleteMessage(Long id, Long userId) {
        baseMapper.hideMessage(userId, id);
    }
}
