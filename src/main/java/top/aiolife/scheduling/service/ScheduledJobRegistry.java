package top.aiolife.scheduling.service;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.stereotype.Component;
import top.aiolife.export.service.ExportWorker;
import top.aiolife.record.notification.HomeCardReminderJob;
import top.aiolife.record.notification.WechatSubscriptionService;
import top.aiolife.record.service.MovieCoverBackfillService;
import top.aiolife.record.service.VideoCoverWorker;
import top.aiolife.record.service.WeeklyAnalysisJob;
import top.aiolife.record.service.achievement.AchievementJob;
import top.aiolife.sso.autotask.UserLastActiveSyncTask;
import top.aiolife.sso.service.AccountErasureWorker;

/** 仅允许执行明确注册的业务方法，数据库不保存可执行代码。 */
@Component
public class ScheduledJobRegistry {
    public static final String HOME_REMINDER = "life.home-card-reminder";
    public static final String WEEKLY = "life.weekly-analysis";
    public static final String ACHIEVEMENTS = "life.achievements";
    private final AchievementJob achievements;
    private final HomeCardReminderJob reminders;
    private final WeeklyAnalysisJob weekly;

    record PollingJob(String code, String name, int intervalMs, int initialDelayMs, String property, Runnable action) {}

    private final List<PollingJob> polling;
    private final List<String> codes;

    public ScheduledJobRegistry(
            AchievementJob achievements,
            HomeCardReminderJob reminders,
            WeeklyAnalysisJob weekly,
            VideoCoverWorker video,
            MovieCoverBackfillService movie,
            WechatSubscriptionService wechat,
            AccountErasureWorker erasure,
            UserLastActiveSyncTask active,
            ExportWorker exports) {
        this.achievements = achievements;
        this.reminders = reminders;
        this.weekly = weekly;
        polling = List.of(
                new PollingJob(
                        "life.video-cover",
                        "视频封面导入",
                        5000,
                        15000,
                        "aio.life.server.video-cover.poll-ms",
                        video::runBatch),
                new PollingJob("life.movie-cover", "观影封面补全", 2000, 15000, null, movie::processNext),
                new PollingJob("life.wechat-delivery", "微信订阅消息投递", 60000, 30000, null, wechat::deliverPending),
                new PollingJob("sso.account-erasure", "注销账号清理", 60000, 60000, null, erasure::cleanup),
                new PollingJob(
                        "sso.last-active",
                        "用户活跃时间同步",
                        60000,
                        0,
                        "spring.user.last-active.sync-delay-ms",
                        active::syncToDb),
                new PollingJob("export.poll", "导出任务领取", 5000, 0, null, exports::poll),
                new PollingJob("export.cleanup", "过期导出清理", 60000, 0, null, exports::cleanup));
        codes = Stream.concat(
                        Stream.of(HOME_REMINDER, WEEKLY, ACHIEVEMENTS),
                        polling.stream().map(PollingJob::code))
                .toList();
    }

    List<PollingJob> polling() {
        return polling;
    }

    public List<String> codes() {
        return codes;
    }

    public void requireKnown(String code) {
        if (!codes().contains(code)) {
            throw new IllegalArgumentException("未注册的定时任务");
        }
    }

    public void execute(String code) {
        switch (code) {
            case HOME_REMINDER -> reminders.sendToday();
            case ACHIEVEMENTS -> achievements.refreshAll();
            case WEEKLY -> weekly.sendPreviousWeek();
            default ->
                polling.stream()
                        .filter(job -> job.code().equals(code))
                        .findFirst()
                        .orElseThrow(() -> new IllegalArgumentException("未注册的定时任务"))
                        .action()
                        .run();
        }
    }
}
