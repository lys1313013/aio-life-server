package top.aiolife.feedback;

import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import top.aiolife.feedback.pojo.req.FeedbackCommentCreateReq;
import top.aiolife.feedback.pojo.req.FeedbackCreateReq;
import top.aiolife.feedback.pojo.vo.AdminUserVO;
import top.aiolife.feedback.service.FeedbackRecipients;
import top.aiolife.feedback.service.IFeedbackService;
import top.aiolife.record.api.BaseIntegrationTest;
import top.aiolife.system.pojo.req.SystemConfigUpdateReq;
import top.aiolife.system.service.ISystemConfigService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FeedbackRecipientsIntegrationTest extends BaseIntegrationTest {
    private static final long AUTHOR = 880021L;
    private static final long FIRST = 880042L;
    private static final long SECOND = 9007199254741111L;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    IFeedbackService feedback;

    @Autowired
    ISystemConfigService configs;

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
        assertEquals(
                "[\"9007199254741111\"]",
                configs.getByKey(FeedbackRecipients.KEY).getConfigValue());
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
        submit(SECOND);
        assertEquals(List.of(SECOND, SECOND), receivers());
    }

    private List<Long> receivers() {
        return jdbc.queryForList(
                "SELECT receiver_id FROM message WHERE title='新反馈通知：模拟反馈' AND receiver_id IN (?,?)",
                Long.class,
                FIRST,
                SECOND);
    }

    @Test
    void 普通反馈人仍可接收管理员对本人反馈的回复() {
        demote();
        save("[]");
        var id = submit(FIRST);
        var reply = new FeedbackCommentCreateReq();
        reply.setContent("模拟回复");
        feedback.adminReply(SECOND, id, reply);
        assertEquals(
                1,
                jdbc.queryForObject(
                        "SELECT count(*) FROM message WHERE receiver_id=? AND title='反馈回复通知：模拟反馈'",
                        Integer.class,
                        FIRST));
    }
}
