package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import top.aiolife.core.redis.RedisUtil;
import top.aiolife.record.client.ThirdPartyAccountVerificationClient;
import top.aiolife.record.mapper.UserThirdPartyAccountMapper;
import top.aiolife.record.notification.NotificationCryptoService;
import top.aiolife.record.pojo.entity.UserThirdPartyAccountEntity;
import top.aiolife.record.pojo.req.UserThirdPartyAccountUpdateReq;
import top.aiolife.record.pojo.req.UserThirdPartyAccountVerifyReq;
import top.aiolife.record.pojo.vo.UserThirdPartyAccountVerifyVO;
import top.aiolife.record.service.IUserThirdPartyAccountService;
import top.aiolife.record.service.IWereadService;

/**
 * 用户绑定服务实现类
 */
@Service
@RequiredArgsConstructor
public class UserThirdPartyAccountServiceImpl
        extends ServiceImpl<UserThirdPartyAccountMapper, UserThirdPartyAccountEntity>
        implements IUserThirdPartyAccountService {

    private static final String TOKEN_PURPOSE = "user-bind";
    private static final String SHANBAY = "shanbay";

    private final IWereadService wereadService;

    private final RedisUtil redisUtil;

    private final ThirdPartyAccountVerificationClient verificationClient;

    private final NotificationCryptoService crypto;

    @Override
    public UserThirdPartyAccountEntity getBindByUserIdAndPlatform(Long userId, String platform) {
        return decryptToken(this.getOne(new LambdaQueryWrapper<UserThirdPartyAccountEntity>()
                .eq(UserThirdPartyAccountEntity::getUserId, userId)
                .eq(UserThirdPartyAccountEntity::getEnabled, true)
                .eq(UserThirdPartyAccountEntity::getPlatform, platform)));
    }

    @Override
    public List<UserThirdPartyAccountEntity> listForUser(long userId, boolean includeDisabled) {
        return this.list(new LambdaQueryWrapper<UserThirdPartyAccountEntity>()
                .select(
                        UserThirdPartyAccountEntity::getId,
                        UserThirdPartyAccountEntity::getPlatform,
                        UserThirdPartyAccountEntity::getEnabled,
                        UserThirdPartyAccountEntity::getPlatformUsername,
                        UserThirdPartyAccountEntity::getMetaFields)
                .eq(!includeDisabled, UserThirdPartyAccountEntity::getEnabled, true)
                .eq(UserThirdPartyAccountEntity::getUserId, userId));
    }

    @Override
    public UserThirdPartyAccountVerifyVO verifyForUser(long userId, UserThirdPartyAccountVerifyReq request) {
        String platform = request.getPlatform();
        String username = request.getPlatformUsername() == null
                ? null
                : request.getPlatformUsername().strip();
        String token = null;
        boolean hasCredential = "github".equals(platform) || "weread".equals(platform) || SHANBAY.equals(platform);
        if (hasCredential && StringUtils.hasText(request.getAccessToken())) {
            token = request.getAccessToken().strip();
        }
        if (request.getId() != null) {
            var binding = getById(request.getId());
            if (binding == null || !binding.getUserId().equals(userId)) {
                throw new IllegalArgumentException("记录不存在或无权操作");
            }
            if (hasCredential && token == null && platform.equals(binding.getPlatform())) {
                token = decryptToken(binding).getAccessToken();
            }
        }
        return new UserThirdPartyAccountVerifyVO(verificationClient.verify(platform, username, token));
    }

    @Override
    public boolean createForUser(long userId, UserThirdPartyAccountEntity entity) {
        entity.setUserId(userId);

        if ("weread".equalsIgnoreCase(entity.getPlatform())
                && (entity.getAccessToken() == null || entity.getAccessToken().isBlank())) {
            throw new IllegalArgumentException("微信读书 API Key 不能为空");
        }

        if ("duolingo".equals(entity.getPlatform())) {
            prepareDuolingoBinding(entity);
        }
        if (SHANBAY.equalsIgnoreCase(entity.getPlatform())) {
            entity.setPlatform(SHANBAY);
        } else if ("weread".equalsIgnoreCase(entity.getPlatform())) {
            entity.setPlatform("weread");
        }

        // 停用仍占用平台，不允许创建第二条绑定或覆盖微信读书凭证。
        if (baseMapper.exists(new LambdaQueryWrapper<UserThirdPartyAccountEntity>()
                .eq(UserThirdPartyAccountEntity::getUserId, userId)
                .eq(UserThirdPartyAccountEntity::getPlatform, entity.getPlatform()))) {
            throw new IllegalArgumentException("该平台账号已绑定，请勿重复添加");
        }

        if ("weread".equalsIgnoreCase(entity.getPlatform())) {
            wereadService.connect(userId, entity.getAccessToken().trim());
            return true;
        }
        if (SHANBAY.equals(entity.getPlatform())) {
            prepareShanbayBinding(entity, null);
        }

        entity.fillCreateCommonField(userId);
        if (StringUtils.hasText(entity.getAccessToken())) {
            entity.setAccessTokenCiphertext(encryptToken(userId, entity.getAccessToken()));
        }
        boolean success;
        try {
            success = save(entity);
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("该平台账号已绑定，请勿重复添加", e);
        }
        evictGithubVisibleCache(userId, entity.getPlatform());
        return success;
    }

    @Override
    public boolean updateForUser(
            long userId, UserThirdPartyAccountEntity entity, UserThirdPartyAccountUpdateReq request) {
        entity.setUserId(userId);

        // 检查记录是否存在
        if (entity.getId() == null) {
            throw new IllegalArgumentException("ID不能为空");
        }
        UserThirdPartyAccountEntity exist = getById(entity.getId());
        if (exist == null || !exist.getUserId().equals(userId)) {
            throw new IllegalArgumentException("记录不存在或无权操作");
        }

        String platform = entity.getPlatform() == null ? exist.getPlatform() : entity.getPlatform();
        boolean clearToken = request.hasField("accessToken") && request.getAccessToken() == null;
        if (clearToken && (SHANBAY.equalsIgnoreCase(platform) || "weread".equalsIgnoreCase(platform))) {
            throw new IllegalArgumentException("此平台需要 API Key，请使用解绑操作");
        }
        if (SHANBAY.equalsIgnoreCase(exist.getPlatform()) || SHANBAY.equalsIgnoreCase(entity.getPlatform())) {
            if (!SHANBAY.equalsIgnoreCase(exist.getPlatform())
                    || (entity.getPlatform() != null && !SHANBAY.equalsIgnoreCase(entity.getPlatform()))) {
                throw new IllegalArgumentException("请先解绑，再添加其他平台账号");
            }
            entity.setPlatform(SHANBAY);
            prepareShanbayBinding(entity, exist.getAccessTokenCiphertext());
        }

        if ("weread".equalsIgnoreCase(exist.getPlatform()) || "weread".equalsIgnoreCase(entity.getPlatform())) {
            if (entity.getPlatform() != null && !exist.getPlatform().equalsIgnoreCase(entity.getPlatform())) {
                throw new IllegalArgumentException("请先解绑，再添加其他平台账号");
            }
            // 留空保留原 Key；不接受客户端回写服务端同步元数据。
            if (entity.getAccessToken() != null && !entity.getAccessToken().isBlank()) {
                wereadService.connect(userId, entity.getAccessToken().trim());
            }
            return true;
        }

        boolean duolingo = "duolingo".equals(platform);
        if (duolingo) {
            if (request.hasField("platformUsername") || !"duolingo".equals(exist.getPlatform())) {
                prepareDuolingoBinding(entity);
            }
            entity.setAccessToken(null);
        }
        entity.fillUpdateCommonField(userId);

        // 留空表示保留原令牌；只加密本次提交的新值。
        if (StringUtils.hasText(entity.getAccessToken())) {
            entity.setAccessTokenCiphertext(encryptToken(userId, entity.getAccessToken()));
        } else {
            entity.setAccessTokenCiphertext(null);
        }

        boolean success;
        try {
            // 切换到仅使用公开账号的多邻国时，同时清除旧平台凭证。
            boolean clearName = !SHANBAY.equalsIgnoreCase(platform)
                    && request.hasField("platformUsername")
                    && request.getPlatformUsername() == null;
            boolean clearMeta = request.hasField("metaFields") && request.getMetaFields() == null;
            if (duolingo || clearToken || clearName || clearMeta) {
                success = lambdaUpdate()
                        .eq(UserThirdPartyAccountEntity::getId, entity.getId())
                        .eq(UserThirdPartyAccountEntity::getUserId, userId)
                        .set(duolingo || clearToken, UserThirdPartyAccountEntity::getAccessTokenCiphertext, null)
                        .set(clearName, UserThirdPartyAccountEntity::getPlatformUsername, null)
                        .set(clearMeta, UserThirdPartyAccountEntity::getMetaFields, null)
                        .update(entity);
            } else {
                success = updateById(entity);
            }
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("该平台账号已绑定，请勿重复添加", e);
        }
        if (!success) {
            throw new IllegalArgumentException("记录不存在或无权操作");
        }
        evictGithubVisibleCache(userId, exist.getPlatform());
        return success;
    }

    @Override
    public boolean setEnabledForUser(long userId, long id, boolean enabled) {
        var binding = getById(id);
        if (binding == null || !binding.getUserId().equals(userId)) {
            throw new IllegalArgumentException("记录不存在或无权操作");
        }
        var change = new UserThirdPartyAccountEntity();
        change.setEnabled(enabled);
        change.fillUpdateCommonField(userId);
        boolean updated = lambdaUpdate()
                .eq(UserThirdPartyAccountEntity::getId, id)
                .eq(UserThirdPartyAccountEntity::getUserId, userId)
                .update(change);
        if (!updated) {
            throw new IllegalArgumentException("记录不存在或无权操作");
        }
        evictGithubVisibleCache(userId, binding.getPlatform());
        return true;
    }

    @Override
    public boolean deleteForUser(long userId, long id) {
        UserThirdPartyAccountEntity entity = getById(id);
        if (entity == null || !entity.getUserId().equals(userId)) {
            throw new IllegalArgumentException("无权操作或记录不存在");
        }
        if ("weread".equalsIgnoreCase(entity.getPlatform())) {
            wereadService.disconnect(userId);
            return true;
        }
        boolean success = removeById(id);
        evictGithubVisibleCache(userId, entity.getPlatform());
        return success;
    }

    /**
     * github 绑定变更后失效 Redis 中缓存的「是否展示 GitHub 卡片」决策，使首页判断立即生效
     */
    private void evictGithubVisibleCache(long userId, String platform) {
        if ("github".equals(platform)) {
            redisUtil.delete("github:visible:" + userId);
        }
    }

    private UserThirdPartyAccountEntity decryptToken(UserThirdPartyAccountEntity entity) {
        if (entity != null) {
            String ciphertext = entity.getAccessTokenCiphertext();
            entity.setAccessToken(
                    StringUtils.hasText(ciphertext)
                            ? crypto.decrypt(TOKEN_PURPOSE, ciphertext, aad(entity.getUserId()))
                            : null);
        }
        return entity;
    }

    private void prepareDuolingoBinding(UserThirdPartyAccountEntity entity) {
        String username = entity.getPlatformUsername() == null
                ? ""
                : entity.getPlatformUsername().strip();
        if (!username.matches("[\\p{L}\\p{M}\\p{N}_.-]{1,128}") || username.matches("\\.{1,2}")) {
            throw new IllegalArgumentException("请填写多邻国个人主页 /profile/ 后的用户名");
        }
        entity.setPlatformUsername(username);
        entity.setAccessToken(null);
    }

    private void prepareShanbayBinding(UserThirdPartyAccountEntity entity, String existingCiphertext) {
        String key = entity.getAccessToken();
        if (!StringUtils.hasText(key) && StringUtils.hasText(existingCiphertext)) {
            entity.setPlatformUsername(null);
            return;
        }
        entity.setPlatformUsername(verificationClient.verify(SHANBAY, null, key == null ? null : key.strip()));
    }

    private String encryptToken(long userId, String token) {
        return crypto.encrypt(TOKEN_PURPOSE, token.trim(), aad(userId));
    }

    private static String aad(Long userId) {
        return "user_bind:" + userId;
    }
}
