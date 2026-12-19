package top.aiolife.record.notification;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

import java.util.Arrays;

@Getter
@RequiredArgsConstructor
public enum NotificationBizType {
    HOME_CARD_REMINDER("首页卡片提醒"),
    FEEDBACK_ADMIN("新反馈通知"),
    FEEDBACK_REPLY("反馈回复通知");

    private final String description;

    public static NotificationBizType fromName(String name) {
        return Arrays.stream(values())
                .filter(item -> item.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("不支持的通知类型：" + name));
    }
}
