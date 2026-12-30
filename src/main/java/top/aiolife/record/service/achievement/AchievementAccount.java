package top.aiolife.record.service.achievement;

import cn.hutool.crypto.digest.DigestUtil;
import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONException;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.service.IUserThirdPartyAccountService;

/** 按绑定平台账号隔离未完成进度，查询不读取凭据。微信读书使用连接版本，不按同步时间区分。 */
@Component
@RequiredArgsConstructor
public class AchievementAccount {
    private static final List<String> PLATFORMS = List.of("github", "leetcode", "weread", "duolingo", "shanbay");
    private final IUserThirdPartyAccountService accounts;

    Map<String, String> keys(long userId) {
        Map<String, String> result = new HashMap<>();
        for (var binding : accounts.listForUser(userId)) {
            if (binding.getPlatform() == null || !PLATFORMS.contains(binding.getPlatform())) {
                continue;
            }
            String key = key(binding);
            if (key != null) {
                result.put(binding.getPlatform(), key);
            }
        }
        return Map.copyOf(result);
    }

    public static String key(UserThirdPartyAccountEntity binding) {
        if (binding == null || !StringUtils.hasText(binding.getPlatform())) {
            return null;
        }
        String identity = binding.getPlatformUsername();
        if ("weread".equals(binding.getPlatform())) {
            if (!StringUtils.hasText(binding.getMetaFields())) {
                return null;
            }
            try {
                var meta = JSON.parseObject(binding.getMetaFields());
                identity = meta == null ? null : meta.getString("connectionVersion");
            } catch (JSONException invalid) {
                // 无法确定绑定时只跳过这一来源，不阻断本地和其他平台的图鉴。
                return null;
            }
        }
        if (!StringUtils.hasText(identity)) {
            return null;
        }
        return DigestUtil.sha256Hex(binding.getPlatform() + ":" + identity.strip());
    }
}
