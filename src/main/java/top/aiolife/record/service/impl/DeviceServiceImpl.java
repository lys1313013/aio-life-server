package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.stereotype.Service;
import java.time.LocalDate;
import java.util.List;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.constant.ResponseCodeConst;
import lombok.RequiredArgsConstructor;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.pojo.vo.DeviceStatisticsVO;
import top.aiolife.record.service.IDeviceService;

/**
 * 设备服务实现
 *
 * @author Lys
 * @date 2025/04/04 19:21
 */
@Service
@RequiredArgsConstructor
public class DeviceServiceImpl extends ServiceImpl<IDeviceMapper, DeviceEntity> implements IDeviceService {

    private final RecordImageService images;

    @Override
    public PageResp<DeviceEntity> pageForUser(long userId, DeviceQuery condition, int page, int pageSize) {
        LambdaQueryWrapper<DeviceEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DeviceEntity::getUserId, userId);
        if (condition != null) {
            wrapper.eq(SysUtil.isNotEmpty(condition.getType()), DeviceEntity::getType, condition.getType());
            IlikeQuery.anyOf(wrapper, SysUtil.isNotEmpty(condition.getName()), condition.getName(),
                    DeviceEntity::getName);
            matchKeyword(wrapper, condition.getKeyword());
        }
        QueryOrder.descNullsLast(wrapper, DeviceEntity::getPurchaseDate).orderByDesc(DeviceEntity::getId);
        Page<DeviceEntity> result = baseMapper.selectPage(new Page<>(page, pageSize), wrapper);
        images.fill(userId, AttachmentBizType.DEVICE, result.getRecords(), DeviceEntity::getId, DeviceEntity::setFileId);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    @Override
    public List<DeviceStatisticsVO> statisticsForUser(long userId, String keyword) {
        LambdaQueryWrapper<DeviceEntity> filter = new LambdaQueryWrapper<>();
        matchKeyword(filter, keyword);
        return baseMapper.statistics(userId, filter);
    }

    private void matchKeyword(LambdaQueryWrapper<DeviceEntity> wrapper, String keyword) {
        IlikeQuery.anyOfLiteral(wrapper, keyword,
                DeviceEntity::getName, DeviceEntity::getSpec, DeviceEntity::getRemark);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createForUser(long userId, DeviceEntity entity) {
        validateDates(entity.getPurchaseDate(), entity.getEndDate());
        entity.setId(null);
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        if (baseMapper.insert(entity) == 0) return false;
        images.replace(userId, AttachmentBizType.DEVICE, entity.getId(), entity.getFileId());
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateForUser(long userId, long id, DeviceEntity entity, boolean fileIdProvided) {
        DeviceEntity previous = baseMapper.lockOwned(userId, id);
        if (previous == null) return false;
        validateDates(entity.getPurchaseDate() == null ? previous.getPurchaseDate() : entity.getPurchaseDate(),
                entity.getEndDate() == null ? previous.getEndDate() : entity.getEndDate());
        entity.setId(id);
        entity.setUserId(null);
        entity.fillUpdateCommonField(userId);
        LambdaQueryWrapper<DeviceEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(DeviceEntity::getId, id);
        wrapper.eq(DeviceEntity::getUserId, userId);
        if (baseMapper.update(entity, wrapper) == 0) return false;
        if (fileIdProvided) images.replace(userId, AttachmentBizType.DEVICE, id, entity.getFileId());
        return true;
    }

    private void validateDates(LocalDate purchaseDate, LocalDate endDate) {
        if (purchaseDate != null && endDate != null && endDate.isBefore(purchaseDate)) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "结束日期不能早于购买日期");
        }
    }

    @Override
    public DeviceEntity getOwnedOrNull(long userId, long id) {
        DeviceEntity entity = baseMapper.selectOne(new LambdaQueryWrapper<DeviceEntity>()
                .eq(DeviceEntity::getId, id)
                .eq(DeviceEntity::getUserId, userId));
        if (entity != null) entity.setFileId(images.find(userId, AttachmentBizType.DEVICE, id));
        return entity;
    }
}
