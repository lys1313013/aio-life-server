package top.aiolife.record.notification;

import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import top.aiolife.scheduling.service.ScheduledJobRules;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.system.mapper.HomeCardPreferenceMapper;

/** 每个用户每天一条未完成汇总，同步和异步渠道分别按事件去重。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeCardReminderJob {
    private final HomeCardPreferenceMapper preferences;
    private final UserMapper users;
    private final HomeCardReminderService reminders;
    private final List<AbstractNotificationSender> senders;
    private final NotificationPreferenceService notificationPreferences;
    private final WechatSubscriptionService wechat;
    private final NotificationSendGuard guard;

    public void sendToday() {
        LocalDate today = LocalDate.now(ScheduledJobRules.ZONE);
        long cursor = Long.MIN_VALUE;
        int failed = 0;
        while (true) {
            var batch = preferences.reminderRecipients(cursor);
            if (batch.isEmpty()) {
                break;
            }
            for (long userId : batch) {
                if (!today.equals(LocalDate.now(ScheduledJobRules.ZONE))) {
                    return;
                }
                try {
                    deliver(userId, today);
                } catch (RuntimeException ex) {
                    failed++;
                    log.warn("首页提醒处理失败 userId={} type={}", userId, ex.getClass().getSimpleName());
                }
            }
            cursor = batch.getLast();
        }
        if (failed > 0) {
            throw new IllegalStateException("首页提醒处理失败账号数 " + failed);
        }
    }

    private void deliver(long userId, LocalDate today) {
        var user = users.selectById(userId);
        if (user == null || user.getErasureRequestedAt() != null) {
            return;
        }
        var type = NotificationBizType.HOME_CARD_REMINDER;
        var pending = reminders.pendingTitles(userId);
        if (pending.isEmpty() || !today.equals(LocalDate.now(ScheduledJobRules.ZONE))) {
            return;
        }
        String content = String.join("、", pending);
        var request = new NotificationRequest(
                userId, type.name(), "今日还有 " + pending.size() + " 项未完成", content, "home-card:" + today + ":" + userId);
        for (var sender : senders) {
            try {
                if (notificationPreferences.isChannelEnabled(userId, type.name(), sender.getChannel())) {
                    guard.sendOnce(sender, user, request, HtmlUtils.htmlEscape(content));
                }
            } catch (RuntimeException ex) {
                log.warn(
                        "首页提醒渠道处理失败 userId={} channel={} type={}",
                        userId,
                        sender.getChannel(),
                        ex.getClass().getSimpleName());
            }
        }
        wechat.sendIfEnabled(request);
    }
}
