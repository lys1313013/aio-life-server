package top.aiolife.scheduling.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import top.aiolife.record.service.achievement.AchievementJob;
import top.aiolife.record.notification.HomeCardReminderJob;
import top.aiolife.record.service.WeeklyAnalysisJob;

/** 仅允许执行明确注册的业务方法，数据库不保存可执行代码。 */
@Component
@RequiredArgsConstructor
public class ScheduledJobRegistry {
    public static final String HOME_REMINDER = "life.home-card-reminder";
    public static final String WEEKLY = "life.weekly-analysis";
    public static final String ACHIEVEMENTS = "life.achievements";
    private final AchievementJob achievements;
    private final HomeCardReminderJob reminders;
    private final WeeklyAnalysisJob weekly;

    public List<String> codes() { return List.of(HOME_REMINDER, WEEKLY, ACHIEVEMENTS); }

    public void requireKnown(String code) {
        if (!codes().contains(code)) throw new IllegalArgumentException("未注册的定时任务");
    }

    public void execute(String code) {
        switch (code) {
            case HOME_REMINDER -> reminders.sendToday();
            case ACHIEVEMENTS -> achievements.refreshAll();
            case WEEKLY -> weekly.sendPreviousWeek();
            default -> throw new IllegalArgumentException("未注册的定时任务");
        }
    }
}
