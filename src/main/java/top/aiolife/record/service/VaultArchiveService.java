package top.aiolife.record.service;

import java.util.HashSet;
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
import top.aiolife.record.pojo.entity.PasswordVaultEntity;
import top.aiolife.record.pojo.entity.PasswordVaultKeyEntity;
import top.aiolife.record.pojo.req.VaultArchiveReq;
import top.aiolife.record.pojo.req.VaultArchiveRowReq;
import top.aiolife.record.pojo.req.VaultKeyReq;
import top.aiolife.record.pojo.vo.VaultArchiveVO;
import top.aiolife.record.pojo.vo.VaultKeyVO;

/** 只处理密文。初始化、改密、备份和恢复与普通写入共用用户行锁。 */
@Service
@RequiredArgsConstructor
public class VaultArchiveService {
    private static final Pattern KEY = Pattern.compile("k1[.][0-9a-f]{64}[.][0-9a-f]{120}");
    // 空备注仍有 12 字节 IV 和 16 字节认证标签，密码必须另有非空密文。
    private static final int EMPTY_FIELD_LENGTH = "v1.".length() + (12 + 16) * 2;
    private static final Pattern SECRET = Pattern.compile("v1[.][0-9a-f]+");
    private static final Pattern SALT = Pattern.compile("[0-9a-f]{64}");
    private final IPasswordVaultMapper records;
    private final PasswordVaultKeyMapper keys;

    private static void require(boolean valid, String message) {
        if (!valid) throw new ApiException(ResponseCodeConst.PARAM_FAIL, message);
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
        require(validSecret(password) && password.length() > EMPTY_FIELD_LENGTH
                && (remark == null || validSecret(remark)), "密码或备注密文格式错误");
        require(remark == null || !password.regionMatches(3, remark, 3, 24), "字段随机数不能重复");
    }

    private static boolean validSecret(String value) {
        return value != null && value.length() >= EMPTY_FIELD_LENGTH
                && value.length() % 2 == 1 && SECRET.matcher(value).matches();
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
        require(Objects.equals(current.getWrappedKey(), request.getPreviousKey()),
                "密码库已变化，请刷新重试");
        validateKey(request.getWrappedKey());
        if (current.getWrappedKey() == null) {
            insertKey(owner, request.getWrappedKey());
        } else {
            var key = keys.selectById(owner);
            key.setWrappedKey(request.getWrappedKey());
            require(keys.updateById(key) == 1, "更新密钥失败");
        }
    }

    @Transactional
    public VaultArchiveVO archive(long owner) {
        var current = status(owner);
        require(current.getWrappedKey() != null, "请先初始化密码库");
        var rows = records.archive(owner);
        for (var row : rows) {
            validateSecrets(row.getPassword(), row.getRemark(), row.getSalt());
        }
        var result = new VaultArchiveVO();
        result.setOwnerId(current.getOwnerId());
        result.setWrappedKey(current.getWrappedKey());
        result.setRows(rows);
        return result;
    }

    /** 恢复只允许插入，不得覆盖其他设备已初始化的库，逻辑删除行也算已有记录。 */
    @Transactional
    public void restore(long owner, VaultArchiveReq request) {
        require(IdCodec.encode(owner).equals(request.getOwnerId()), "备份所属账号不匹配");
        validateKey(request.getWrappedKey());
        require(request.getRows() != null, "备份记录缺失");
        lock(owner);
        require(keys.selectById(owner) == null && records.countAll(owner) == 0,
                "只能恢复到当前账号未初始化的空密码库");

        var salts = new HashSet<String>();
        var ids = new HashSet<Long>();
        for (var row : request.getRows()) {
            require(row != null && row.getIsDeleted() != null && (row.getIsDeleted() == 0 || row.getIsDeleted() == 1),
                    "备份记录状态无效");
            validateSecrets(row.getPassword(), row.getRemark(), row.getSalt());
            long id = IdCodec.decode(row.getId());
            require(id > 0 && ids.add(id) && salts.add(row.getSalt()), "备份记录标识无效或重复");
            insertRecord(owner, id, row);
        }
        insertKey(owner, request.getWrappedKey());
    }

    private void insertRecord(long owner, long id, VaultArchiveRowReq row) {
        require(row.getTitle() != null && row.getCreateTime() != null && row.getUpdateTime() != null, "备份字段缺失");
        var record = new PasswordVaultEntity();
        record.setId(id);
        record.setUserId(owner);
        record.setCreateUser(owner);
        record.setUpdateUser(owner);
        record.setCreateTime(row.getCreateTime());
        record.setUpdateTime(row.getUpdateTime());
        record.setTitle(row.getTitle());
        record.setWebsite(row.getWebsite());
        record.setUsername(row.getUsername());
        record.setCategory(row.getCategory());
        record.setFavorite(row.getFavorite());
        record.setIsDeleted(row.getIsDeleted());
        record.setSalt(row.getSalt());
        record.setPassword(row.getPassword());
        record.setRemark(row.getRemark());
        require(records.insert(record) == 1, "恢复失败");
    }
}
