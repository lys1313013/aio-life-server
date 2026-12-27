package top.aiolife.feedback.service;

import java.util.LinkedHashSet;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;
import top.aiolife.feedback.mapper.FeedbackMapper;
import top.aiolife.sso.pojo.entity.UserEntity;

/** 名单只表达订阅意愿，投递资格始终由当前有效的管理员身份决定。 */
@Service
@RequiredArgsConstructor
public class FeedbackRecipients {
    public static final String KEY = "feedback.notify_admin_ids";

    private final FeedbackMapper mapper;
    private final ObjectMapper json;

    public List<UserEntity> candidates() {
        return mapper.selectFeedbackAdmins(null);
    }

    public void validate(String value) {
        var ids = parse(value);
        if (!ids.isEmpty() && mapper.selectFeedbackAdmins(ids).size() != ids.size()) {
            throw new IllegalArgumentException("反馈通知接收人必须是有效管理员，请刷新后重新选择");
        }
    }

    /** 过滤已失效的选项，避免客户端保存时再次提交已无法选择的账号。 */
    public String visibleValue(String value) {
        if (value == null) return null;
        return json.writeValueAsString(eligible(value).stream().map(user -> user.getId().toString()).toList());
    }

    public List<UserEntity> current() {
        return eligible(mapper.lockRecipientConfig(KEY));
    }

    /** 出队时在同一事务中复核名单与身份，外部发送不占用数据库锁。 */
    @Transactional
    public boolean canDeliver(long userId) {
        return configuredIds(mapper.lockRecipientConfig(KEY)).contains(userId)
                && !mapper.selectFeedbackAdmins(List.of(userId)).isEmpty();
    }

    private List<UserEntity> eligible(String value) {
        var ids = configuredIds(value);
        return ids.isEmpty() ? List.of() : mapper.selectFeedbackAdmins(ids);
    }

    private List<Long> configuredIds(String value) {
        try {
            return parse(value);
        } catch (IllegalArgumentException invalid) {
            return List.of();
        }
    }

    private List<Long> parse(String value) {
        if (value == null) return List.of();
        try {
            var array = json.readTree(value);
            if (array == null || !array.isArray()) throw new IllegalArgumentException("接收人必须为数组");
            var ids = new LinkedHashSet<Long>();
            for (var item : array) {
                if (!item.isString() || !item.asString().matches("[1-9][0-9]{0,18}")) {
                    throw new IllegalArgumentException("接收人 ID 必须为正整数字符串");
                }
                ids.add(Long.parseLong(item.asString()));
            }
            return List.copyOf(ids);
        } catch (JacksonException | NumberFormatException invalid) {
            throw new IllegalArgumentException("反馈通知接收人格式错误");
        }
    }
}
