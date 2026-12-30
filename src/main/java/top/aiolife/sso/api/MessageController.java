package top.aiolife.sso.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Size;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.QueryParams;
import top.aiolife.core.resq.ApiResponse;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.web.CurrentUserId;
import top.aiolife.record.pojo.vo.WeeklyAnalysisVO;
import top.aiolife.record.service.WeeklyAnalysisService;
import top.aiolife.sso.convertor.SsoApiConvertor;
import top.aiolife.sso.pojo.entity.MessageEntity;
import top.aiolife.sso.pojo.query.MessagePageQuery;
import top.aiolife.sso.pojo.req.MessageCreateReq;
import top.aiolife.sso.pojo.vo.MessageConversationVO;
import top.aiolife.sso.pojo.vo.MessageVO;
import top.aiolife.sso.service.IMessageService;

/**
 * 用户消息控制器
 *
 * @author Lys
 * @date 2026/11/13
 */
@Tag(name = "消息")
@RestController
@RequestMapping("/message")
@RequiredArgsConstructor
@Validated
public class MessageController {

    private final IMessageService messageService;
    private final WeeklyAnalysisService weekly;

    @Operation(summary = "查看我的一周生活分析")
    @GetMapping("/{id}/weekly-analysis")
    public ApiResponse<WeeklyAnalysisVO> weeklyAnalysis(@CurrentUserId String userId, @PathVariable String id) {
        return ApiResponse.success(weekly.detail(IdCodec.decode(userId), IdCodec.decode(id)));
    }

    @Operation(summary = "查询我的消息")
    @GetMapping("/list")
    public ApiResponse<List<MessageVO>> list(
            @CurrentUserId String userId, @RequestParam(required = false) Boolean isRead) {
        List<MessageEntity> messages = messageService.listByUserId(IdCodec.decode(userId), isRead);
        var rows = SsoApiConvertor.INSTANCE.toMessageVOList(messages);
        weekly.fillSummaries(IdCodec.decode(userId), rows);
        return ApiResponse.success(rows);
    }

    @Operation(summary = "分页查询我的消息")
    @GetMapping("/page")
    public ApiResponse<PageResp<MessageVO>> queryPage(
            @CurrentUserId String userId, @QueryParams MessagePageQuery query) {
        var result = SsoApiConvertor.INSTANCE.toMessageVOPage(messageService.pageForUser(
                IdCodec.decode(userId), query.getIsRead(), query.getPage(), query.getPageSize()));
        weekly.fillSummaries(IdCodec.decode(userId), result.getItems());
        return ApiResponse.success(result);
    }

    @Operation(summary = "分页查询我的会话")
    @GetMapping("/conversations")
    public ApiResponse<PageResp<MessageConversationVO>> conversations(
            @CurrentUserId String userId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "30") int pageSize,
            @RequestParam(defaultValue = "false") boolean unreadOnly,
            @RequestParam(required = false) @Size(max = 80) String keyword) {
        return ApiResponse.success(
                messageService.conversations(IdCodec.decode(userId), page, pageSize, unreadOnly, keyword));
    }

    @Operation(summary = "查询会话消息", description = "按消息 ID 查询历史或增量，beforeId 和 afterId 互斥，增量按 ID 升序")
    @GetMapping("/conversations/{peer}/messages")
    public ApiResponse<List<MessageVO>> conversation(
            @CurrentUserId String userId,
            @PathVariable String peer,
            @RequestParam(required = false) String beforeId,
            @RequestParam(required = false) String afterId,
            @RequestParam(defaultValue = "30") int pageSize) {
        var rows = SsoApiConvertor.INSTANCE.toMessageVOList(messageService.conversation(
                IdCodec.decode(userId),
                conversationPeer(peer),
                IdCodec.decodeOrNull(beforeId),
                IdCodec.decodeOrNull(afterId),
                pageSize));
        weekly.fillSummaries(IdCodec.decode(userId), rows);
        return ApiResponse.success(rows);
    }

    @Operation(summary = "标记会话已读")
    @PutMapping("/conversations/{peer}/read")
    public ApiResponse<Void> markConversationRead(
            @CurrentUserId String userId, @PathVariable String peer, @RequestParam(required = false) String throughId) {
        messageService.markConversationRead(
                IdCodec.decode(userId), conversationPeer(peer), IdCodec.decodeOrNull(throughId));
        return ApiResponse.success();
    }

    @Operation(summary = "删除我的会话")
    @DeleteMapping("/conversations/{peer}")
    public ApiResponse<Void> deleteConversation(@CurrentUserId String userId, @PathVariable String peer) {
        messageService.deleteConversation(IdCodec.decode(userId), conversationPeer(peer));
        return ApiResponse.success();
    }

    private Long conversationPeer(String peer) {
        return "system".equals(peer) ? null : IdCodec.decode(peer);
    }

    @Operation(summary = "查询未读消息数量")
    @GetMapping("/unread-count")
    public ApiResponse<Map<String, Integer>> unreadCount(@CurrentUserId String userId) {
        long count = messageService.getUnreadCount(IdCodec.decode(userId));
        Map<String, Integer> result = new HashMap<>();
        result.put("count", Math.toIntExact(count));
        return ApiResponse.success(result);
    }

    @Operation(summary = "标记消息已读")
    @PutMapping("/read/{id}")
    public ApiResponse<Void> markAsRead(@CurrentUserId String userId, @PathVariable String id) {
        messageService.markAsRead(IdCodec.decode(id), IdCodec.decode(userId));
        return ApiResponse.success();
    }

    @Operation(summary = "标记全部消息已读")
    @PutMapping("/read-all")
    public ApiResponse<Void> markAllAsRead(@CurrentUserId String userId) {
        messageService.markAllAsRead(IdCodec.decode(userId));
        return ApiResponse.success();
    }

    @Operation(summary = "创建消息")
    @PostMapping
    public ApiResponse<MessageVO> create(
            @CurrentUserId String userId, @Valid @RequestBody MessageCreateReq messageReq) {
        MessageEntity message = SsoApiConvertor.INSTANCE.fromMessageCreateReq(messageReq);
        return ApiResponse.success(
                SsoApiConvertor.INSTANCE.toMessageVO(messageService.createForUser(IdCodec.decode(userId), message)));
    }

    @Operation(summary = "删除我的消息")
    @DeleteMapping("/{id}")
    public ApiResponse<Void> delete(@CurrentUserId String userId, @PathVariable String id) {
        messageService.deleteMessage(IdCodec.decode(id), IdCodec.decode(userId));
        return ApiResponse.success();
    }
}
