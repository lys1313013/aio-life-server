package top.aiolife.record.notification;

import java.util.List;
import org.junit.jupiter.api.Test;
import top.aiolife.config.JsonConfig;
import top.aiolife.record.mapper.NotificationPreferenceMapper;
import top.aiolife.record.pojo.entity.NotificationPreferenceEntity;
import top.aiolife.record.pojo.req.NotificationPreferenceUpdateReq;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WechatSubscriptionPreferenceTest {
    private final NotificationPreferenceMapper preferences = mock(NotificationPreferenceMapper.class);
    private final NotificationPreferenceService service = new NotificationPreferenceService(preferences);

    @Test
    void 空数组恢复默认但缺少列表或开关不得覆盖偏好() throws Exception {
        var json = JsonConfig.apiMapper();
        var missing = json.readValue("{}", NotificationPreferenceUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.updatePreferences(7L, missing));
        var partial = json.readValue("""
                {"items":[{"bizType":"HOME_CARD_REMINDER","channel":"EMAIL"}]}
                """, NotificationPreferenceUpdateReq.class);
        assertThrows(IllegalArgumentException.class, () -> service.updatePreferences(7L, partial));
        verify(preferences, never()).delete(any());
        verify(preferences, never()).insert(any(NotificationPreferenceEntity.class));
        var reset = json.readValue("{\"items\":[]}", NotificationPreferenceUpdateReq.class);
        service.updatePreferences(7L, reset);
        verify(preferences).delete(any());
    }

    @Test
    void 新用户微信默认关闭且只出现在首页提醒中() {
        when(preferences.selectList(any())).thenReturn(List.of());
        var all = service.listPreferences(7L);
        var reminder = all.stream()
                .filter(p -> p.getBizType().equals("HOME_CARD_REMINDER"))
                .findFirst()
                .orElseThrow();
        assertEquals(
                List.of("STATION", "EMAIL", "WECHAT_MINI"),
                reminder.getChannels().stream()
                        .map(channel -> channel.getChannel())
                        .toList());
        assertEquals(
                List.of(1, 1, 0),
                reminder.getChannels().stream()
                        .map(channel -> channel.getIsEnabled())
                        .toList());
        all.stream()
                .filter(p -> !p.getBizType().equals("HOME_CARD_REMINDER"))
                .forEach(p -> assertEquals(
                        List.of("STATION", "EMAIL"),
                        p.getChannels().stream().map(c -> c.getChannel()).toList()));
        assertTrue(service.isChannelEnabled(7L, "HOME_CARD_REMINDER", "EMAIL"));
        assertFalse(service.isChannelEnabled(7L, "HOME_CARD_REMINDER", "WECHAT_MINI"));
    }

    @Test
    void 旧渠道偏好不回显且不能重新写入() {
        var saved = new NotificationPreferenceEntity();
        saved.setBizType("HOME_CARD_REMINDER");
        saved.setChannel("REMOVED");
        saved.setIsEnabled(1);
        when(preferences.selectList(any())).thenReturn(List.of(saved));
        assertTrue(service.listPreferences(7L).stream()
                .flatMap(p -> p.getChannels().stream())
                .noneMatch(c -> saved.getChannel().equals(c.getChannel())));
        assertFalse(service.isChannelEnabled(7L, saved.getBizType(), saved.getChannel()));

        var item = new NotificationPreferenceUpdateReq.Item();
        item.setBizType(saved.getBizType());
        item.setChannel(saved.getChannel());
        item.setIsEnabled(1);
        var request = new NotificationPreferenceUpdateReq();
        request.setItems(List.of(item));
        assertThrows(IllegalArgumentException.class, () -> service.updatePreferences(7L, request));
        verify(preferences, never()).updateById(any(NotificationPreferenceEntity.class));
        verify(preferences, never()).insert(any(NotificationPreferenceEntity.class));
    }

    @Test
    void 不允许为未实现的业务打开微信提醒() {
        var item = new NotificationPreferenceUpdateReq.Item();
        item.setBizType("FEEDBACK_REPLY");
        item.setChannel("WECHAT_MINI");
        item.setIsEnabled(1);
        var request = new NotificationPreferenceUpdateReq();
        request.setItems(List.of(item));
        assertThrows(IllegalArgumentException.class, () -> service.updatePreferences(7L, request));
        verify(preferences, never()).insert(any(NotificationPreferenceEntity.class));
    }
}
