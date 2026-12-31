package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.enums.SqlKeyword;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.core.constant.ResponseCodeConst;
import top.aiolife.core.exception.ApiException;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.query.DeviceFilterQuery;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.pojo.vo.DeviceStatisticsVO;
import top.aiolife.record.service.IDeviceService;
import top.aiolife.record.service.RecordImageService;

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
        wrapper.eq(DeviceEntity::getUserId, userId).orderByDesc(DeviceEntity::getIsPinned);
        if (condition != null) {
            wrapper.eq(SysUtil.isNotEmpty(condition.getType()), DeviceEntity::getType, condition.getType());
            wrapper.eq(SysUtil.isNotEmpty(condition.getStatus()), DeviceEntity::getStatus, condition.getStatus());
            IlikeQuery.anyOf(
                    wrapper, SysUtil.isNotEmpty(condition.getName()), condition.getName(), DeviceEntity::getName);
            applyFilters(wrapper, condition);
            if (condition.getSort() != null) {
                // 已固定与未固定分组排序，组内缺失值排最后，零元参与正常排序。
                switch (condition.getSort()) {
                    case RATING_DESC ->
                        wrapper.getExpression()
                                .add(
                                        SqlKeyword.ORDER_BY,
                                        () -> "NULLIF(rating, " + ItemRating.UNRATED + ") DESC NULLS LAST");
                    case RATING_ASC ->
                        wrapper.getExpression()
                                .add(
                                        SqlKeyword.ORDER_BY,
                                        () -> "NULLIF(rating, " + ItemRating.UNRATED + ") ASC NULLS LAST");
                    case PRICE_DESC -> QueryOrder.descNullsLast(wrapper, DeviceEntity::getPurchasePrice);
                    case PRICE_ASC -> QueryOrder.ascNullsLast(wrapper, DeviceEntity::getPurchasePrice);
                }
            }
        }
        if ((condition == null || condition.getSort() == null) && baseMapper.hasCustomOrder(userId)) {
            wrapper.orderByAsc(DeviceEntity::getSortOrder).orderByDesc(DeviceEntity::getId);
        } else {
            QueryOrder.descNullsLast(wrapper, DeviceEntity::getPurchaseDate).orderByDesc(DeviceEntity::getId);
        }
        Page<DeviceEntity> result = baseMapper.selectPage(new Page<>(page, pageSize), wrapper);
        images.fill(
                userId, AttachmentBizType.DEVICE, result.getRecords(), DeviceEntity::getId, DeviceEntity::setFileId);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    @Override
    public List<DeviceStatisticsVO> statisticsForUser(long userId, DeviceFilterQuery condition) {
        LambdaQueryWrapper<DeviceEntity> filter = new LambdaQueryWrapper<>();
        applyFilters(filter, condition);
        return baseMapper.statistics(userId, filter);
    }

    private void applyFilters(LambdaQueryWrapper<DeviceEntity> wrapper, DeviceFilterQuery condition) {
        LocalDate start = condition.getStartDate();
        LocalDate end = condition.getEndDate();
        BigDecimal min = condition.getMinPrice();
        BigDecimal max = condition.getMaxPrice();
        if (start != null && end != null && start.isAfter(end)) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "开始日期不能晚于结束日期");
        }
        validatePrice(min);
        validatePrice(max);
        if (min != null && max != null && min.compareTo(max) > 0) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "最低价不能高于最高价");
        }
        wrapper.ge(start != null, DeviceEntity::getPurchaseDate, start)
                .le(end != null, DeviceEntity::getPurchaseDate, end)
                .ge(min != null, DeviceEntity::getPurchasePrice, min)
                .le(max != null, DeviceEntity::getPurchasePrice, max);
        IlikeQuery.anyOfLiteral(
                wrapper, condition.getKeyword(), DeviceEntity::getName, DeviceEntity::getSpec, DeviceEntity::getRemark);
    }

    private void validatePrice(BigDecimal price) {
        if (price != null && (price.signum() < 0 || price.scale() > 2 || price.precision() - price.scale() > 8)) {
            throw new ApiException(ResponseCodeConst.PARAM_FAIL, "价格须为非负数，最多8位整数、2位小数");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean createForUser(long userId, DeviceEntity entity) {
        validateDates(entity.getPurchaseDate(), entity.getEndDate());
        entity.setId(null);
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        if (baseMapper.insert(entity) == 0) {
            return false;
        }
        images.replace(userId, AttachmentBizType.DEVICE, entity.getId(), entity.getFileId());
        return true;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public boolean updateForUser(long userId, long id, DeviceUpdateReq request) {
        DeviceEntity previous = baseMapper.lockOwned(userId, id);
        if (previous == null) {
            return false;
        }
        var entity = RecordApiConvertor.INSTANCE.fromDeviceUpdateReq(request);
        validateDates(
                request.hasField("purchaseDate") ? entity.getPurchaseDate() : previous.getPurchaseDate(),
                request.hasField("endDate") ? entity.getEndDate() : previous.getEndDate());
        entity.setId(id);
        entity.setUserId(null);
        entity.fillUpdateCommonField(userId);
        LambdaUpdateWrapper<DeviceEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.set(request.hasField("spec") && entity.getSpec() == null, DeviceEntity::getSpec, null);
        wrapper.set(request.hasField("type") && entity.getType() == null, DeviceEntity::getType, null);
        wrapper.set(request.hasField("status") && entity.getStatus() == null, DeviceEntity::getStatus, null);
        wrapper.set(request.hasField("remark") && entity.getRemark() == null, DeviceEntity::getRemark, null);
        wrapper.set(
                request.hasField("purchaseDate") && entity.getPurchaseDate() == null,
                DeviceEntity::getPurchaseDate,
                null);
        wrapper.set(
                request.hasField("purchasePrice") && entity.getPurchasePrice() == null,
                DeviceEntity::getPurchasePrice,
                null);
        wrapper.set(
                request.hasField("purchasePlace") && entity.getPurchasePlace() == null,
                DeviceEntity::getPurchasePlace,
                null);
        wrapper.set(request.hasField("endDate") && entity.getEndDate() == null, DeviceEntity::getEndDate, null);
        wrapper.eq(DeviceEntity::getId, id);
        wrapper.eq(DeviceEntity::getUserId, userId);
        if (baseMapper.update(entity, wrapper) == 0) {
            return false;
        }
        if (request.hasField("fileId")) {
            images.replace(userId, AttachmentBizType.DEVICE, id, entity.getFileId());
        }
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
        if (entity != null) {
            entity.setFileId(images.find(userId, AttachmentBizType.DEVICE, id));
        }
        return entity;
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public List<String> move(long userId, ItemMoveReq request) {
        return ItemOrder.move(
                baseMapper.lockOrder(userId), request, changes -> baseMapper.updateOrder(userId, changes));
    }
}
