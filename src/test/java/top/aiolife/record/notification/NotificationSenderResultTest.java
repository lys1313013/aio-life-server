package top.aiolife.record.notification;

import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.record.service.IMailService;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.service.IMessageService;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class NotificationSenderResultTest {
    @Test
    void email_成功返回真失败返回假() throws Exception {
        var mail = mock(IMailService.class);
        var sender = new EmailNotificationSender();
        ReflectionTestUtils.setField(sender, "mailService", mail);
        var user = new UserEntity();
        user.setId(7L);
        user.setEmail("user@example.com");
        assertTrue(sender.send(user, "title", "html", "text"));
        doThrow(new IllegalStateException("failure")).when(mail).sendHtmlEmail(any(), any(), any(), any(), any());
        assertFalse(sender.send(user, "title", "html", "text"));
    }

    @Test
    void email_没有邮箱不能误记成功() {
        var sender = new EmailNotificationSender();
        var user = new UserEntity();
        user.setId(7L);
        assertFalse(sender.send(user, "title", "html", "text"));
    }

    @Test
    void station_缺少接收人或用户ID不写入消息() {
        var messages = mock(IMessageService.class);
        var sender = new SystemNotificationSender();
        ReflectionTestUtils.setField(sender, "messageService", messages);
        assertFalse(sender.send(null, "title", "html", "text"));
        assertFalse(sender.send(new UserEntity(), "title", "html", "text"));
        verifyNoInteractions(messages);
    }

    @Test
    void station_成功返回真失败返回假() {
        var messages = mock(IMessageService.class);
        var sender = new SystemNotificationSender();
        ReflectionTestUtils.setField(sender, "messageService", messages);
        var user = new UserEntity();
        user.setId(7L);
        assertTrue(sender.send(user, "title", "html", "text"));
        when(messages.createMessage(any())).thenThrow(new IllegalStateException("failure"));
        assertFalse(sender.send(user, "title", "html", "text"));
    }
}
