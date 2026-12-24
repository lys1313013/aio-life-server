package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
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
import top.aiolife.record.service.VaultArchiveService;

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

    private final VaultArchiveService archives;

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
        archives.requireReady(userId);
        VaultArchiveService.validateSecrets(entity.getPassword(), entity.getRemark(), entity.getSalt());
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
        baseMapper.insert(entity);
    }

    @Override
    @Transactional
    public void updateForUser(long userId, long id, PasswordVaultUpdateReq request) {
        archives.requireReady(userId);
        if (request.getPassword() != null || request.getSalt() != null || request.getRemark() != null) {
            var current = getOwned(userId, id);
            if (current == null || !current.getSalt().equals(request.getSalt())) {
                throw new ApiException(ResponseCodeConst.PARAM_FAIL, "密码记录已变化，请重新打开");
            }
            VaultArchiveService.validateSecrets(request.getPassword(), request.getRemark(), request.getSalt());
        }
        var update = new LambdaUpdateWrapper<PasswordVaultEntity>()
                .eq(PasswordVaultEntity::getId, id)
                .eq(PasswordVaultEntity::getUserId, userId)
                .set(request.getTitle() != null, PasswordVaultEntity::getTitle, request.getTitle())
                .set(request.hasField("website"), PasswordVaultEntity::getWebsite, request.getWebsite())
                .set(request.hasField("category"), PasswordVaultEntity::getCategory, request.getCategory())
                .set(request.hasField("username"), PasswordVaultEntity::getUsername, request.getUsername())
                .set(request.getPassword() != null, PasswordVaultEntity::getPassword, request.getPassword())
                .set(request.hasField("remark"), PasswordVaultEntity::getRemark, request.getRemark())
                .set(request.getFavorite() != null, PasswordVaultEntity::getFavorite, request.getFavorite())
                .set(PasswordVaultEntity::getUpdateUser, userId)
                .set(PasswordVaultEntity::getUpdateTime, LocalDateTime.now());
        if (baseMapper.update(null, update) != 1) {
            throw new ApiException(ResponseCodeConst.COMMON_FAIL, "记录不存在或无权限操作");
        }
    }

    @Override
    @Transactional
    public void deleteForUser(long userId, long id) {
        archives.requireReady(userId);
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

        Set<String> categorySet = new LinkedHashSet<>(Arrays.asList(
                "工作", "生活", "学习", "金融", "社交", "游戏", "其他"));
        for (PasswordVaultEntity entity : list) {
            if (entity.getCategory() != null && !entity.getCategory().isEmpty()) {
                categorySet.add(entity.getCategory());
            }
        }
        return new ArrayList<>(categorySet);
    }
}
