package top.aiolife.sso.service;

import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.Cacheable;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import top.aiolife.sso.mapper.UserMapper;

/** 用户资料和基本信息共用一个 Redis 条目，只存展示字段，不用于鉴权。 */
@Service
@RequiredArgsConstructor
public class UserProfileCache {
    public static final String CACHE_NAME = "userInfo:v1";
    private final UserMapper users;
    private final UserAvatarFileService avatars;

    public record Profile(
            Long id,
            String nickname,
            String accountUsername,
            boolean hasPassword,
            boolean wechatBound,
            String phoneMasked,
            String email,
            String introduction,
            List<String> roles,
            UserAvatarFileService.AvatarSource avatar) {}

    @Cacheable(
            cacheNames = CACHE_NAME,
            key = "#userId",
            unless = "#result == null",
            condition =
                    "!T(org.springframework.transaction.support.TransactionSynchronizationManager).isActualTransactionActive()")
    public Profile get(long userId) {
        var user = users.selectById(userId);
        if (user == null) {
            return null;
        }
        String phone = user.getPhone();
        String masked = StringUtils.hasText(phone)
                ? "+" + user.getPhoneCountryCode() + " ****" + phone.substring(Math.max(0, phone.length() - 4))
                : null;
        return new Profile(
                user.getId(),
                user.getNickname(),
                user.getUsername(),
                StringUtils.hasText(user.getPassword()),
                StringUtils.hasText(user.getWechatOpenid()),
                masked,
                user.getEmail(),
                user.getIntroduction(),
                StringUtils.hasText(user.getRole()) ? List.of(user.getRole().split(",")) : List.of("user"),
                avatars.source(userId));
    }
}
