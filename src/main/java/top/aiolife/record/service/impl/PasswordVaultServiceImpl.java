package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.record.mapper.IPasswordVaultMapper;
import top.aiolife.record.pojo.entity.PasswordVaultEntity;
import top.aiolife.record.pojo.req.PasswordVaultUpdateReq;
import top.aiolife.record.service.IPasswordVaultService;
import top.aiolife.record.service.VaultKeyService;

/**
 * 密码库Service实现
 *
 * @author Lys
 * @date 2026/04/28
 */
@Service
@RequiredArgsConstructor
public class PasswordVaultServiceImpl extends ServiceImpl<IPasswordVaultMapper, PasswordVaultEntity>
        implements IPasswordVaultService {

    private final VaultKeyService vaultKeys;

    @Override
    public List<PasswordVaultEntity> listForUser(long userId) {
        LambdaQueryWrapper<PasswordVaultEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(PasswordVaultEntity::getUserId, userId);
        QueryOrder.descNullsLast(wrapper, PasswordVaultEntity::getUpdateTime, PasswordVaultEntity::getId);
        return baseMapper.selectList(wrapper);
    }

    @Override
    public PasswordVaultEntity getOwned(long userId, long id) {
        return baseMapper.selectOne(new LambdaQueryWrapper<PasswordVaultEntity>()
                .eq(PasswordVaultEntity::getId, id)
                .eq(PasswordVaultEntity::getUserId, userId));
    }

    @Override
    @Transactional
    public void createForUser(long userId, PasswordVaultEntity entity) {
        vaultKeys.requireReady(userId);
        VaultKeyService.validateSecrets(entity.getPassword(), entity.getRemark(), entity.getSalt());
        entity.setUserId(userId);
        entity.setCreateUser(userId);
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        if (entity.getFavorite() == null) {
            entity.setFavorite(false);
        }
        if (entity.getCategory() == null || entity.getCategory().isEmpty()) {
            entity.setCategory("其他");
        }
        // requireReady 持有本人的行锁，检查与插入处于同一事务。
        var existing = baseMapper.findCreation(userId, entity.getSalt());
        if (existing != null) {
            if (Integer.valueOf(0).equals(existing.getIsDeleted())
                    && Objects.equals(existing.getTitle(), entity.getTitle())
                    && Objects.equals(existing.getWebsite(), entity.getWebsite())
                    && Objects.equals(existing.getCategory(), entity.getCategory())
                    && Objects.equals(existing.getUsername(), entity.getUsername())
                    && Objects.equals(existing.getPassword(), entity.getPassword())
                    && Objects.equals(existing.getRemark(), entity.getRemark())
                    && Objects.equals(existing.getFavorite(), entity.getFavorite())) {
                return;
            }
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "该记录已提交，请刷新密码库后确认");
        }
        baseMapper.insert(entity);
    }

    @Override
    @Transactional
    public void updateForUser(long userId, long id, PasswordVaultUpdateReq request) {
        vaultKeys.requireReady(userId);
        boolean password = request.getPassword() != null;
        boolean remark = request.hasField("remark");
        if (password != (request.getPreviousPassword() != null)
                || remark != request.hasField("previousRemark")
                || (password || remark) != (request.getSalt() != null)) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "修改密码或备注时请提供对应的原密文和记录标识");
        }
        if (password || remark) {
            // 所有记录写入均先锁定同一用户行。在锁内按字段核对详情快照，未编辑的密文使用数据库最新值。
            var current = getOwned(userId, id);
            if (current == null || !request.getSalt().equals(current.getSalt())) {
                throw new ApiException(ResponseCodeConst.PARAM_FAIL, "密码记录已变化，请重新打开核对");
            }
            if ((password && !request.getPreviousPassword().equals(current.getPassword()))
                    || (remark && !Objects.equals(request.getPreviousRemark(), current.getRemark()))) {
                // 首次提交已完成但回执丢失时，仅确认完全一致的结果，不再次写入任何字段。
                if (matchesUpdate(current, request)) {
                    return;
                }
                throw new ApiException(ResponseCodeConst.COMMON_FAIL, "密码或备注已被修改，请重新打开核对");
            }
            VaultKeyService.validateSecrets(
                    password ? request.getPassword() : current.getPassword(),
                    remark ? request.getRemark() : current.getRemark(),
                    current.getSalt());
        }
        var update = new LambdaUpdateWrapper<PasswordVaultEntity>()
                .eq(PasswordVaultEntity::getId, id)
                .eq(PasswordVaultEntity::getUserId, userId)
                .set(request.getTitle() != null, PasswordVaultEntity::getTitle, request.getTitle())
                .set(request.hasField("website"), PasswordVaultEntity::getWebsite, request.getWebsite())
                .set(request.hasField("category"), PasswordVaultEntity::getCategory, request.getCategory())
                .set(request.hasField("username"), PasswordVaultEntity::getUsername, request.getUsername())
                .set(password, PasswordVaultEntity::getPassword, request.getPassword())
                .set(remark, PasswordVaultEntity::getRemark, request.getRemark())
                .set(request.getFavorite() != null, PasswordVaultEntity::getFavorite, request.getFavorite())
                .set(PasswordVaultEntity::getUpdateUser, userId)
                .set(PasswordVaultEntity::getUpdateTime, LocalDateTime.now());
        if (baseMapper.update(null, update) != 1) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "记录不存在或无权限操作");
        }
    }

    private static boolean matchesUpdate(PasswordVaultEntity current, PasswordVaultUpdateReq request) {
        return (request.getPassword() == null || request.getPassword().equals(current.getPassword()))
                && (!request.hasField("remark") || Objects.equals(request.getRemark(), current.getRemark()))
                && (request.getTitle() == null || request.getTitle().equals(current.getTitle()))
                && (!request.hasField("website") || Objects.equals(request.getWebsite(), current.getWebsite()))
                && (!request.hasField("category") || Objects.equals(request.getCategory(), current.getCategory()))
                && (!request.hasField("username") || Objects.equals(request.getUsername(), current.getUsername()))
                && (request.getFavorite() == null || request.getFavorite().equals(current.getFavorite()));
    }

    @Override
    @Transactional
    public void deleteForUser(long userId, long id) {
        vaultKeys.requireReady(userId);
        baseMapper.delete(new LambdaQueryWrapper<PasswordVaultEntity>()
                .eq(PasswordVaultEntity::getId, id)
                .eq(PasswordVaultEntity::getUserId, userId));
    }

    @Override
    public List<String> listCategories(long userId) {
        LambdaQueryWrapper<PasswordVaultEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(PasswordVaultEntity::getUserId, userId);
        wrapper.select(PasswordVaultEntity::getCategory);
        wrapper.groupBy(PasswordVaultEntity::getCategory);
        List<PasswordVaultEntity> list = baseMapper.selectList(wrapper);

        Set<String> categorySet = new LinkedHashSet<>(Arrays.asList("工作", "生活", "学习", "金融", "社交", "游戏", "其他"));
        for (PasswordVaultEntity entity : list) {
            if (entity.getCategory() != null && !entity.getCategory().isEmpty()) {
                categorySet.add(entity.getCategory());
            }
        }
        return new ArrayList<>(categorySet);
    }
}
