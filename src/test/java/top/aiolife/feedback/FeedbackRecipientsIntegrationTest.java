package top.aiolife.feedback;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import top.aiolife.feedback.pojo.req.FeedbackCommentCreateReq;
import top.aiolife.feedback.pojo.req.FeedbackCreateReq;
import top.aiolife.feedback.pojo.vo.AdminUserVO;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.feedback.service.IFeedbackService;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.record.notification.FeishuAppClient;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.service.FeishuNotificationService;
import top.aiolife.record.pojo.req.FeishuChannelSaveReq;
import top.aiolife.system.pojo.req.SystemConfigUpdateReq;
import top.aiolife.system.service.ISystemConfigService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** 隔离 PostgreSQL 与 Redis，站内信和飞书队列真实落库，外部发送使用替身。 */
@TestPropertySource(properties = "AIO_LIFE_NOTIFICATION_ENCRYPTION_KEY=feedback-integration-fixture")
class FeedbackRecipientsIntegrationTest extends BaseIntegrationTest {
    private static final long AUTHOR = 880021L;
    private static final long FIRST = 880042L;
    private static final long SECOND = 9007199254741111L;

    @Autowired JdbcTemplate jdbc;
    @Autowired IFeedbackService feedback;
    @Autowired ISystemConfigService configs;
    @Autowired FeishuNotificationService feishu;
    @Autowired NotificationCryptoService crypto;
    @MockitoBean FeishuAppClient client;

    @BeforeEach
    void prepare() {
        jdbc.execute("""
                INSERT INTO sys_user (id, username, nickname, role, is_deleted) VALUES
                (880021,'feedback-author','提交人','user',0),
                (880042,'feedback-first','管理员甲','admin',0),
                (9007199254741111,'feedback-second','管理员乙','user,admin',0),
                (880043,'feedback-other','其他角色','admin_helper',0),
                (880044,'feedback-deleted','已删除','admin',1)
                """);
        for (long id : List.of(FIRST, SECOND)) {
            jdbc.update("""
                    INSERT INTO notification_channel_config
                    (id,user_id,channel,is_enabled,app_id,app_secret_ciphertext,receiver_open_id)
                    VALUES (?,?,'FEISHU',1,'fixture',?,?)
                    """, id, id, crypto.encrypt("synthetic"), "recipient-" + id);
        }
        save("[\"880042\",\"9007199254741111\"]");
    }

    private void save(String value) {
        var request = new SystemConfigUpdateReq();
        request.setConfigValue(value);
        configs.update(FeedbackRecipients.KEY, request, SECOND);
    }

    private long submit(long user) {
        var input = new FeedbackCreateReq();
        input.setTitle("模拟反馈");
        input.setContent("模拟内容");
        input.setFeedbackType("BUG");
        return Long.parseLong(feedback.create(user, input).getId());
    }

    private void demote() {
        jdbc.update("UPDATE sys_user SET role='user' WHERE id=?", FIRST);
    }

    @Test
    void 名单与候选只接受完整管理员角色_过滤失效项并允许清空() {
        var ids = feedback.listAdminUsers().stream().map(AdminUserVO::getId).toList();
        assertTrue(ids.contains(Long.toString(SECOND)));
        assertFalse(ids.contains("880043"));
        assertFalse(ids.contains("880044"));
        demote();
        assertEquals("[\"9007199254741111\"]", configs.getByKey(FeedbackRecipients.KEY).getConfigValue());
        for (String value : List.of("[\"880042\"]", "[\"880043\"]", "[\"880044\"]", "[880021]", "{}")) {
            assertThrows(IllegalArgumentException.class, () -> save(value));
        }
        save("[]");
        submit(AUTHOR);
        assertTrue(receivers().isEmpty());
    }

    @Test
    void 撤权后旧名单不能向原管理员发新反馈或追加评论() {
        demote();
        long id = submit(AUTHOR);
        var comment = new FeedbackCommentCreateReq();
        comment.setContent("模拟补充");
        feedback.addComment(AUTHOR, id, comment);
        assertEquals(List.of(SECOND, SECOND), receivers());
        assertEquals(List.of(SECOND, SECOND), jdbc.queryForList(
                "SELECT user_id FROM notification_delivery WHERE biz_type='FEEDBACK_ADMIN' AND user_id IN (?,?)",
                Long.class, FIRST, SECOND));
        submit(SECOND);
        assertEquals(List.of(SECOND, SECOND), receivers());
    }

    private List<Long> receivers() {
        return jdbc.queryForList("SELECT receiver_id FROM message WHERE title='新反馈通知：模拟反馈' AND receiver_id IN (?,?)",
                Long.class, FIRST, SECOND);
    }

    @Test
    void 待发送期间降权及重试前移出名单均终止投递() {
        submit(AUTHOR);
        demote();
        when(client.send(any(), any(), any(), any()))
                .thenReturn(new FeishuAppClient.SendResult(false, "TEMP", "模拟重试", true, false));
        feishu.retryPending();
        verify(client).send(any(), any(), eq("recipient-" + SECOND), any());
        assertEquals("RECIPIENT_REVOKED", code(FIRST));
        assertEquals("TEMP", code(SECOND));

        save("[]");
        jdbc.update("UPDATE notification_delivery SET next_retry_time=now() - interval '1 minute' WHERE user_id=?", SECOND);
        feishu.retryPending();
        assertEquals("RECIPIENT_REVOKED", code(SECOND));
        verifyNoMoreInteractions(client);
    }

    @Test
    void 重试前改绑或关闭反馈渠道均不再投递() {
        submit(AUTHOR);
        when(client.send(any(), any(), any(), any()))
                .thenReturn(new FeishuAppClient.SendResult(false, "TEMP", "模拟重试", true, false));
        feishu.retryPending();
        verify(client).send(any(), any(), eq("recipient-" + FIRST), any());
        verify(client).send(any(), any(), eq("recipient-" + SECOND), any());
        jdbc.update("UPDATE notification_channel_config SET receiver_open_id='other' WHERE user_id=?", FIRST);
        jdbc.update("INSERT INTO notification_preference(id,user_id,channel,biz_type,is_enabled) VALUES(?,?,'FEISHU','FEEDBACK_ADMIN',0)", SECOND, SECOND);
        jdbc.update("UPDATE notification_delivery SET next_retry_time=now() - interval '1 minute' WHERE user_id IN (?,?)", FIRST, SECOND);
        feishu.retryPending();
        assertEquals("RECIPIENT_CHANGED", code(FIRST));
        assertEquals("CHANNEL_DISABLED", code(SECOND));
        verifyNoMoreInteractions(client);
    }

    @Test
    void 解绑后重新绑定也不恢复旧投递() {
        submit(AUTHOR);
        rebind(FIRST);
        assertEquals("RECIPIENT_CHANGED", code(FIRST));
    }

    private void rebind(long userId) {
        var clear = new FeishuChannelSaveReq();
        clear.setOpenId(null);
        feishu.saveConfig(userId, clear);
        var bind = new FeishuChannelSaveReq();
        bind.setOpenId("recipient-" + userId);
        bind.setIsEnabled(1);
        feishu.saveConfig(userId, bind);
    }

    @Test
    void 同批首条发送期间下一条解绑重绑_取消记录不再发送() {
        submit(AUTHOR);
        jdbc.update("UPDATE notification_delivery SET create_time=create_time - interval '1 minute' WHERE user_id=?", FIRST);
        when(client.send(any(), any(), eq("recipient-" + FIRST), any())).thenAnswer(invocation -> {
            assertEquals("SENDING", status(FIRST));
            assertEquals("PENDING", status(SECOND));
            rebind(SECOND);
            assertEquals("RECIPIENT_CHANGED", code(SECOND));
            return new FeishuAppClient.SendResult(true, "0", null, false, false);
        });

        feishu.retryPending();
        assertEquals("SUCCESS", status(FIRST));
        assertEquals("FAILED", status(SECOND));
        assertEquals("RECIPIENT_CHANGED", code(SECOND));
        verify(client, never()).send(any(), any(), eq("recipient-" + SECOND), any());
    }

    @Test
    void 已发请求的迟到回执不能覆盖取消状态() {
        save("[\"880042\"]");
        submit(AUTHOR);
        when(client.send(any(), any(), any(), any())).thenAnswer(invocation -> {
            rebind(FIRST);
            return new FeishuAppClient.SendResult(true, "0", null, false, false);
        });

        feishu.retryPending();
        feishu.retryPending();
        verify(client).send(any(), any(), eq("recipient-" + FIRST), any());
        assertEquals("FAILED", status(FIRST));
        assertEquals("RECIPIENT_CHANGED", code(FIRST));
    }

    @Test
    void 临时失败按时重试且成功时清除错误和重试时间() {
        save("[\"880042\"]");
        submit(AUTHOR);
        when(client.send(any(), any(), any(), any())).thenReturn(
                new FeishuAppClient.SendResult(false, "TEMP", "模拟重试", true, false),
                new FeishuAppClient.SendResult(true, "0", null, false, false));
        feishu.retryPending();
        feishu.retryPending();
        verify(client).send(any(), any(), any(), any());
        assertEquals("RETRY", status(FIRST));
        assertEquals("TEMP", code(FIRST));
        jdbc.update("UPDATE notification_delivery SET next_retry_time=now() - interval '1 minute' WHERE user_id=?", FIRST);

        feishu.retryPending();
        verify(client, times(2)).send(any(), any(), any(), any());
        assertEquals("SUCCESS", status(FIRST));
        assertEquals(1, jdbc.queryForObject("""
                SELECT count(*) FROM notification_delivery WHERE user_id=? AND retry_count=1
                AND next_retry_time IS NULL AND error_message IS NULL
                """, Integer.class, FIRST));
    }

    @Test
    void 已换租约的旧回执不能完成新任务且过期后可以恢复() {
        save("[\"880042\"]");
        submit(AUTHOR);
        var success = new FeishuAppClient.SendResult(true, "0", null, false, false);
        when(client.send(any(), any(), any(), any())).thenAnswer(invocation -> {
            // 模拟旧工作线程恢复时，另一实例已领取同一条任务。
            jdbc.update("""
                    UPDATE notification_delivery SET next_retry_time=next_retry_time + interval '1 minute'
                    WHERE user_id=? AND status='SENDING'
                    """, FIRST);
            return success;
        }).thenReturn(success);

        feishu.retryPending();
        feishu.retryPending();
        verify(client).send(any(), any(), any(), any());
        assertEquals("SENDING", status(FIRST));
        jdbc.update("UPDATE notification_delivery SET next_retry_time=now() - interval '1 minute' WHERE user_id=?", FIRST);
        feishu.retryPending();
        verify(client, times(2)).send(any(), any(), any(), any());
        assertEquals("SUCCESS", status(FIRST));
    }

    private String status(long user) {
        return jdbc.queryForObject("SELECT status FROM notification_delivery WHERE user_id=? AND biz_type='FEEDBACK_ADMIN'",
                String.class, user);
    }

    @Test
    void 普通反馈人仍可接收管理员对本人反馈的回复() {
        demote();
        save("[]");
        var id = submit(FIRST);
        var reply = new FeedbackCommentCreateReq();
        reply.setContent("模拟回复");
        feedback.adminReply(SECOND, id, reply);
        when(client.send(any(), any(), any(), any()))
                .thenReturn(new FeishuAppClient.SendResult(true, "0", null, false, false));
        feishu.retryPending();
        verify(client).send(any(), any(), eq("recipient-" + FIRST), any());
        assertEquals(1, jdbc.queryForObject(
                "SELECT count(*) FROM message WHERE receiver_id=? AND title='反馈回复通知：模拟反馈'",
                Integer.class, FIRST));
    }

    private String code(long user) {
        return jdbc.queryForObject("SELECT provider_code FROM notification_delivery WHERE user_id=? AND biz_type='FEEDBACK_ADMIN'",
                String.class, user);
    }
}
