package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.metadata.IPage;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.time.LocalDateTime;
import java.util.List;
import lombok.AllArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.bankcard.service.BankCardDictionaryGuard;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.mapper.ISysDictDataMapper;
import top.aiolife.record.mapper.ISysDictTypeMapper;
import top.aiolife.record.pojo.entity.SysDictDataEntity;
import top.aiolife.record.pojo.entity.SysDictTypeEntity;
import top.aiolife.record.pojo.query.SysDictTypeQuery;
import top.aiolife.record.pojo.query.SysDictTypeFilterQuery;
import top.aiolife.record.service.ISysDictService;

/**
 * 系统字典服务实现。
 *
 * @author Lys
 * @date 2025/10/03 14:25
 */
@Service
@AllArgsConstructor
public class SysDictServiceImpl implements ISysDictService {

    private final ISysDictDataMapper sysDictDataMapper;

    private final ISysDictTypeMapper sysDictTypeMapper;

    private final BankCardDictionaryGuard bankCardGuard;

    @Override
    public List<SysDictDataEntity> getDictDataByDictType(String dictType) {
        LambdaQueryWrapper<SysDictTypeEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(SysDictTypeEntity::getDictType, dictType);
        SysDictTypeEntity sysDictTypeEntity = sysDictTypeMapper.selectOne(queryWrapper);
        if (sysDictTypeEntity == null) {
            return List.of();
        }
        LambdaQueryWrapper<SysDictDataEntity> typeQueryWrapper = new LambdaQueryWrapper<>();
        typeQueryWrapper.eq(SysDictDataEntity::getDictTypeId, sysDictTypeEntity.getId());
        QueryOrder.ascNullsFirst(typeQueryWrapper, SysDictDataEntity::getSortOrder);
        return sysDictDataMapper.selectList(typeQueryWrapper);
    }

    @Override
    public DictTypeDetail getDictTypeDetail(String dictType) {
        LambdaQueryWrapper<SysDictTypeEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(SysDictTypeEntity::getDictType, dictType);
        SysDictTypeEntity sysDictTypeEntity = sysDictTypeMapper.selectOne(queryWrapper);
        if (sysDictTypeEntity == null) {
            return null;
        }
        LambdaQueryWrapper<SysDictDataEntity> typeQueryWrapper = new LambdaQueryWrapper<>();
        typeQueryWrapper.eq(SysDictDataEntity::getDictTypeId, sysDictTypeEntity.getId());
        QueryOrder.ascNullsFirst(typeQueryWrapper, SysDictDataEntity::getSortOrder);
        return new DictTypeDetail(sysDictTypeEntity, sysDictDataMapper.selectList(typeQueryWrapper));
    }

    @Override
    public PageResp<SysDictDataEntity> pageSysDictData(SysDictTypeQuery condition, int page, int pageSize) {
        Page<SysDictDataEntity> result = sysDictDataMapper.pageWithType(new Page<>(page, pageSize), condition);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    @Override
    @Transactional
    public boolean createSysDictData(SysDictDataEntity entity, long userId) {
        entity.setId(null);
        entity.setCreateUser(userId);
        entity.setUpdateUser(userId);
        try {
            return sysDictDataMapper.insert(entity) > 0;
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("该字典类型下字典值已存在");
        }
    }

    @Override
    @Transactional
    public boolean updateSysDictData(long id, SysDictDataEntity entity, long userId) {
        bankCardGuard.checkBankChange(id, entity.getDictTypeId(), Integer.valueOf(1).equals(entity.getIsDeleted()));
        entity.setId(id);
        entity.setCreateUser(null);
        entity.setUpdateUser(userId);
        try {
            return sysDictDataMapper.updateById(entity) > 0;
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("该字典类型下字典值已存在");
        }
    }

    @Override
    @Transactional
    public boolean deleteSysDictData(long id, long userId) {
        bankCardGuard.checkBankChange(id, null, true);
        return sysDictDataMapper.deleteById(id) > 0;
    }

    @Override
    public PageResp<SysDictTypeEntity> pageSysDictType(SysDictTypeFilterQuery condition, int page, int pageSize) {
        LambdaQueryWrapper<SysDictTypeEntity> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        if (condition != null) {
            IlikeQuery.anyOf(lambdaQueryWrapper, SysUtil.isNotEmpty(condition.getDictName()),
                    condition.getDictName(), SysDictTypeEntity::getDictName);
            if (condition.getSortField() != null) {
                lambdaQueryWrapper.orderBy(true, !condition.isDescending(), switch (condition.getSortField()) {
                    case "dictName" -> SysDictTypeEntity::getDictName;
                    case "dictType" -> SysDictTypeEntity::getDictType;
                    case "remark" -> SysDictTypeEntity::getRemark;
                    case "updateTime" -> SysDictTypeEntity::getUpdateTime;
                    default -> throw new IllegalArgumentException("不支持的字典排序字段");
                });
            }
        }
        lambdaQueryWrapper.orderByAsc(SysDictTypeEntity::getId);

        Page<SysDictTypeEntity> pageRequest = new Page<>(page, pageSize);
        IPage<SysDictTypeEntity> iPage = sysDictTypeMapper.selectPage(pageRequest, lambdaQueryWrapper);
        return PageResp.of(iPage.getRecords(), iPage.getTotal());
    }

    @Override
    @Transactional
    public boolean createSysDictType(SysDictTypeEntity entity, long userId) {
        entity.setId(null);
        entity.setCreateUser(userId);
        entity.setUpdateUser(userId);
        try {
            return sysDictTypeMapper.insert(entity) > 0;
        } catch (DuplicateKeyException e) {
            throw new IllegalArgumentException("字典类型已存在");
        }
    }

    @Override
    @Transactional
    public boolean updateSysDictType(long id, SysDictTypeEntity entity, long userId) {
        bankCardGuard.checkTypeChange(id, entity.getDictType(), Integer.valueOf(1).equals(entity.getIsDeleted()));
        entity.setId(id);
        entity.setCreateUser(null);
        entity.setUpdateUser(userId);
        entity.setUpdateTime(LocalDateTime.now());
        try {
            return sysDictTypeMapper.updateById(entity) > 0;
        } catch (DuplicateKeyException e) {
            throw new IllegalStateException("字典类型已存在");
        }
    }

    @Override
    @Transactional
    public boolean deleteSysDictType(long id, long userId) {
        bankCardGuard.checkTypeChange(id, null, true);
        SysDictTypeEntity entity = new SysDictTypeEntity();
        entity.setId(id);
        entity.setUpdateUser(userId);
        return sysDictTypeMapper.deleteById(entity) > 0;
    }
}
