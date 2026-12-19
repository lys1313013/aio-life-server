package top.aiolife.record.pojo.vo;

/** 首页可见概览的提醒偏好，与展示开关独立。 */
public record HomeCardReminderVO(String cardKey, String title, int isEnabled) {}
