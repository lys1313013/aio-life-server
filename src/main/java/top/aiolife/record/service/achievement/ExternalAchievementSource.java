package top.aiolife.record.service.achievement;

/** 独立调度的外部来源，平台名与账号绑定平台一致。 */
public interface ExternalAchievementSource extends AchievementSource {
    String platform();
}
