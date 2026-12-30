package top.aiolife.sso.service;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.event.TransactionalEventListener;
import top.aiolife.core.util.LogSafeException;
import top.aiolife.record.service.IMailService;

/** 只在提交成功后通知原地址，不向原邮箱透露新邮箱。 */
@Slf4j
@Component
@RequiredArgsConstructor
public class EmailChangeNotification {
    private final IMailService mail;

    @TransactionalEventListener
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void notifyPrevious(EmailBindingService.EmailChanged event) {
        try {
            mail.sendSimpleEmail(
                    event.previous(),
                    "AIO Life 绑定邮箱已变更",
                    "您的 AIO Life 账号已更换绑定邮箱。此邮箱将不再用于该账号的密码找回或通知。如非本人操作，请尽快联系管理员。",
                    "email_changed",
                    null);
        } catch (RuntimeException ex) {
            log.warn("原邮箱变更通知发送失败", LogSafeException.withoutMessages(ex));
        }
    }
}
