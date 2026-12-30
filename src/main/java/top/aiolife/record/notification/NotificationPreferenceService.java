package top.aiolife.record.notification;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.record.mapper.NotificationPreferenceMapper;
import top.aiolife.record.pojo.entity.NotificationPreferenceEntity;
import top.aiolife.record.pojo.req.NotificationPreferenceUpdateReq;
import top.aiolife.record.pojo.vo.NotificationPreferenceVO;

@Service
@RequiredArgsConstructor
public class NotificationPreferenceService {
    private final NotificationPreferenceMapper preferenceMapper;

    public List<NotificationPreferenceVO> listPreferences(long userId) {
        var saved = savedPreferences(userId);
        return Arrays.stream(NotificationBizType.values())
                .map(type -> {
                    List<NotificationPreferenceVO.ChannelState> channels = NotificationChannel.ALL.stream()
                            .filter(ch -> !NotificationChannel.WECHAT_MINI.equals(ch)
                                    || type == NotificationBizType.HOME_CARD_REMINDER)
                            .map(ch -> {
                                String key = type.name() + ":" + ch;
                                return NotificationPreferenceVO.ChannelState.builder()
                                        .channel(ch)
                                        .isEnabled(enabled(saved.get(key), ch) ? 1 : 0)
                                        .build();
                            })
                            .toList();
                    return NotificationPreferenceVO.builder()
                            .bizType(type.name())
                            .description(type.getDescription())
                            .visible(true)
                            .channels(channels)
                            .build();
                })
                .toList();
    }

    @Transactional(rollbackFor = Exception.class)
    public List<NotificationPreferenceVO> updatePreferences(long userId, NotificationPreferenceUpdateReq req) {
        if (req == null || req.getItems() == null) {
            throw new IllegalArgumentException("通知偏好不能为空");
        }
        if (req.getItems().isEmpty()) {
            preferenceMapper.delete(new LambdaQueryWrapper<NotificationPreferenceEntity>()
                    .eq(NotificationPreferenceEntity::getUserId, userId));
            return listPreferences(userId);
        }
        var saved = savedPreferences(userId);
        for (NotificationPreferenceUpdateReq.Item item : req.getItems()) {
            if (item == null || item.getIsEnabled() == null || (item.getIsEnabled() != 0 && item.getIsEnabled() != 1)) {
                throw new IllegalArgumentException("通知开关必须为 0 或 1");
            }
            NotificationBizType.fromName(item.getBizType());
            if (item.getChannel() == null || !NotificationChannel.ALL.contains(item.getChannel())) {
                throw new IllegalArgumentException("不支持的通知渠道：" + item.getChannel());
            }
            if (NotificationChannel.WECHAT_MINI.equals(item.getChannel())
                    && !NotificationBizType.HOME_CARD_REMINDER.name().equals(item.getBizType())) {
                throw new IllegalArgumentException("微信订阅消息目前仅支持首页卡片提醒");
            }
            NotificationPreferenceEntity entity = saved.get(item.getBizType() + ":" + item.getChannel());
            if (entity == null) {
                entity = new NotificationPreferenceEntity();
                entity.setUserId(userId);
                entity.setBizType(item.getBizType());
                entity.setChannel(item.getChannel());
                entity.fillCreateCommonField(userId);
                entity.setIsEnabled(item.getIsEnabled());
                preferenceMapper.insert(entity);
            } else {
                entity.setIsEnabled(item.getIsEnabled());
                entity.fillUpdateCommonField(userId);
                preferenceMapper.updateById(entity);
            }
        }
        return listPreferences(userId);
    }

    public boolean isChannelEnabled(long userId, String bizType, String channel) {
        NotificationBizType.fromName(bizType);
        if (!NotificationChannel.ALL.contains(channel)) {
            return false;
        }
        var preference = preferenceMapper.selectOne(new LambdaQueryWrapper<NotificationPreferenceEntity>()
                .eq(NotificationPreferenceEntity::getUserId, userId)
                .eq(NotificationPreferenceEntity::getBizType, bizType)
                .eq(NotificationPreferenceEntity::getChannel, channel));
        return enabled(preference, channel);
    }

    private static boolean enabled(NotificationPreferenceEntity preference, String channel) {
        return preference == null
                ? !NotificationChannel.WECHAT_MINI.equals(channel)
                : Integer.valueOf(1).equals(preference.getIsEnabled());
    }

    private Map<String, NotificationPreferenceEntity> savedPreferences(long userId) {
        return preferenceMapper
                .selectList(new LambdaQueryWrapper<NotificationPreferenceEntity>()
                        .eq(NotificationPreferenceEntity::getUserId, userId))
                .stream()
                .collect(Collectors.toMap(e -> e.getBizType() + ":" + e.getChannel(), Function.identity()));
    }
}
