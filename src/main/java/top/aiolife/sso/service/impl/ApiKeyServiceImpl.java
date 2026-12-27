package top.aiolife.sso.service.impl;

import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.http.HttpStatus;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.mapper.ApiKeyMapper;
import top.aiolife.sso.pojo.entity.ApiKeyEntity;
import top.aiolife.sso.service.IApiKeyService;

import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.List;

/**
 * API Key Service 实现类
 *
 * @author Lys
 * @date 2026/03/09
 */
@Service
@RequiredArgsConstructor
public class ApiKeyServiceImpl extends ServiceImpl<ApiKeyMapper, ApiKeyEntity> implements IApiKeyService {

    private static final SecureRandom RANDOM = new SecureRandom();
    private static final int MAX_GENERATE_ATTEMPTS = 5;
    private static final String HASH_DOMAIN = "api-key:v1:";
    private static final int KEY_PREFIX_LENGTH = 12;

    @Override
    @Transactional
    public ApiKeyEntity updateRemark(Long userId, Long id, String remark) {
        String value = remark == null ? null : remark.trim();
        boolean updated = this.update(new LambdaUpdateWrapper<ApiKeyEntity>()
                .eq(ApiKeyEntity::getId, id)
                .eq(ApiKeyEntity::getUserId, userId)
                .set(ApiKeyEntity::getRemark, value)
                .set(ApiKeyEntity::getUpdateUser, userId)
                .set(ApiKeyEntity::getUpdateTime, LocalDateTime.now()));
        if (!updated) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "API Key 不存在或已删除");
        }
        return this.getById(id);
    }

    @Override
    public void deleteOwned(Long userId, Long id) {
        this.remove(new LambdaQueryWrapper<ApiKeyEntity>()
                .eq(ApiKeyEntity::getId, id)
                .eq(ApiKeyEntity::getUserId, userId));
    }

    @Override
    public ApiKeyEntity generateApiKey(Long userId, String remark, Integer expireDays) {
        for (int attempt = 0; attempt < MAX_GENERATE_ATTEMPTS; attempt++) {
            ApiKeyEntity entity = new ApiKeyEntity();
            entity.setUserId(userId);
            entity.setRemark(remark);
            byte[] bytes = new byte[16];
            RANDOM.nextBytes(bytes);
            String apiKey = "ak-" + HexFormat.of().formatHex(bytes);
            entity.setApiKey(apiKey);
            entity.setKeyPrefix(apiKey.substring(0, KEY_PREFIX_LENGTH));
            entity.setApiKeyHash(hash(apiKey));
            if (expireDays != null && expireDays > 0) {
                entity.setExpiredAt(LocalDateTime.now().plusDays(expireDays));
            }
            entity.setCreateUser(userId);
            entity.setUpdateUser(userId);
            try {
                this.save(entity);
                return entity;
            } catch (DuplicateKeyException ignored) {
                // 唯一索引冲突时重新生成；每次 save 是独立自动提交语句，不处于未结束事务。
            }
        }
        throw new IllegalStateException("API Key 生成冲突，请稍后重试");
    }

    @Override
    public List<ApiKeyEntity> listByUserId(Long userId) {
        return this.list(new LambdaQueryWrapper<ApiKeyEntity>()
                .eq(ApiKeyEntity::getUserId, userId)
                .orderByDesc(ApiKeyEntity::getCreateTime));
    }

    @Override
    public ApiKeyEntity getByApiKey(String apiKey) {
        if (apiKey == null || apiKey.isBlank()) {
            return null;
        }
        return this.getOne(new LambdaQueryWrapper<ApiKeyEntity>()
                .eq(ApiKeyEntity::getApiKeyHash, hash(apiKey)));
    }

    private static String hash(String apiKey) {
        return DigestUtil.sha256Hex(HASH_DOMAIN + apiKey);
    }
}
