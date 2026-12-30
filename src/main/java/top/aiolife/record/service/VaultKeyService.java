package top.aiolife.record.service;

import java.util.Objects;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.mapper.PasswordVaultKeyMapper;
import top.aiolife.record.pojo.entity.PasswordVaultKeyEntity;
import top.aiolife.record.pojo.req.VaultKeyReq;
import top.aiolife.record.pojo.vo.VaultKeyVO;

/** 管理密码库密钥封装并校验字段密文。初始化、改密与记录写入共用用户行锁。 */
@Service
@RequiredArgsConstructor
public class VaultKeyService {
    private static final Pattern KEY = Pattern.compile("k1[.][0-9a-f]{64}[.][0-9a-f]{120}");
    // 空备注仍有 12 字节 IV 和 16 字节认证标签，密码必须另有非空密文。
    private static final int EMPTY_FIELD_LENGTH = "v1.".length() + (12 + 16) * 2;
    private static final Pattern SECRET = Pattern.compile("v1[.][0-9a-f]+");
    private static final Pattern SALT = Pattern.compile("[0-9a-f]{64}");
    private final IPasswordVaultMapper records;
    private final PasswordVaultKeyMapper keys;

    private static void require(boolean valid, String message) {
        if (!valid) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, message);
        }
    }

    private void lock(long owner) {
        require(records.lockOwner(owner) != null, "密码库不可用");
    }

    public void requireReady(long owner) {
        lock(owner);
        var key = keys.selectById(owner);
        require(key != null, "请先初始化密码库");
        validateKey(key.getWrappedKey());
    }

    private static void validateKey(String wrapped) {
        require(wrapped != null && KEY.matcher(wrapped).matches(), "密钥封装格式错误");
    }

    public static void validateSecrets(String password, String remark, String salt) {
        require(salt != null && SALT.matcher(salt).matches(), "记录标识无效");
        require(
                validSecret(password)
                        && password.length() > EMPTY_FIELD_LENGTH
                        && (remark == null || validSecret(remark)),
                "密码或备注密文格式错误");
        require(remark == null || !password.regionMatches(3, remark, 3, 24), "字段随机数不能重复");
    }

    private static boolean validSecret(String value) {
        return value != null
                && value.length() >= EMPTY_FIELD_LENGTH
                && value.length() % 2 == 1
                && SECRET.matcher(value).matches();
    }

    @Transactional
    public VaultKeyVO status(long owner) {
        lock(owner);
        var entity = keys.selectById(owner);
        var result = new VaultKeyVO();
        result.setOwnerId(IdCodec.encode(owner));
        if (entity == null) {
            require(records.countAll(owner) == 0, "密码库缺少密钥封装，已阻止重新初始化");
        } else {
            validateKey(entity.getWrappedKey());
            result.setWrappedKey(entity.getWrappedKey());
        }
        return result;
    }

    private void insertKey(long owner, String wrapped) {
        var key = new PasswordVaultKeyEntity();
        key.setUserId(owner);
        key.setWrappedKey(wrapped);
        require(keys.insert(key) == 1, "密码库初始化失败");
    }

    @Transactional
    public void saveKey(long owner, VaultKeyReq request) {
        var current = status(owner);
        require(Objects.equals(current.getWrappedKey(), request.getPreviousKey()), "密码库已变化，请刷新重试");
        validateKey(request.getWrappedKey());
        if (current.getWrappedKey() == null) {
            insertKey(owner, request.getWrappedKey());
        } else {
            var key = keys.selectById(owner);
            key.setWrappedKey(request.getWrappedKey());
            require(keys.updateById(key) == 1, "更新密钥失败");
        }
    }
}
