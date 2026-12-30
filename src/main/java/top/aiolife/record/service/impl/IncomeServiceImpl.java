package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.core.toolkit.support.SFunction;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.query.QueryOrder;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.enums.LedgerSort;
import top.aiolife.record.mapper.IIncomeMapper;
import top.aiolife.record.pojo.entity.IncomeEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.query.IncomeQuery;
import top.aiolife.record.pojo.req.IncomeUpdateReq;
import top.aiolife.record.pojo.vo.IncStaByYearVO;
import top.aiolife.record.pojo.vo.IncStaticByYearVO;
import top.aiolife.record.pojo.vo.IncomePageVO;
import top.aiolife.record.service.IIncomeService;
import top.aiolife.record.service.UserDictDataService;

/**
 * 收入服务实现
 *
 * @author Lys
 * @date 2025/09/14 21:09
 */
@Service
@RequiredArgsConstructor
public class IncomeServiceImpl extends ServiceImpl<IIncomeMapper, IncomeEntity> implements IIncomeService {

    private final UserDictDataService userDictDataService;

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public IncomePageVO pageForUser(long userId, IncomeQuery condition, int page, int pageSize) {
        LambdaQueryWrapper<IncomeEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(IncomeEntity::getUserId, userId);
        if (condition != null) {
            if (SysUtil.isNotEmpty(condition.getIncomeTypeId())) {
                wrapper.eq(IncomeEntity::getIncomeTypeId, IdCodec.decode(condition.getIncomeTypeId()));
            }
            if (SysUtil.isNotEmpty(condition.getYear())) {
                LocalDate start = LocalDate.parse(condition.getYear() + "-01-01");
                wrapper.ge(IncomeEntity::getIncomeDate, start).lt(IncomeEntity::getIncomeDate, start.plusYears(1));
            }
            wrapper.ge(
                    SysUtil.isNotEmpty(condition.getStartTime()),
                    IncomeEntity::getIncomeDate,
                    condition.getStartTime());
            wrapper.le(SysUtil.isNotEmpty(condition.getEndTime()), IncomeEntity::getIncomeDate, condition.getEndTime());
            wrapper.lt(
                    SysUtil.isNotEmpty(condition.getEndTimeBefore()),
                    IncomeEntity::getIncomeDate,
                    condition.getEndTimeBefore());
        }
        IncomePageVO result = baseMapper.summarize(wrapper);
        LedgerSort sort = condition == null ? null : condition.getSort();
        if (sort != null && sort != LedgerSort.DATE_ASC && sort != LedgerSort.DATE_DESC) {
            SFunction<IncomeEntity, ?> column = switch (sort) {
                case AMOUNT_ASC, AMOUNT_DESC -> IncomeEntity::getGrossAmount;
                case TYPE_ASC, TYPE_DESC -> IncomeEntity::getIncomeTypeId;
                case UPDATED_ASC, UPDATED_DESC -> IncomeEntity::getUpdateTime;
                case REMARK_ASC, REMARK_DESC -> IncomeEntity::getRemark;
                default -> throw new IllegalArgumentException("不支持的排序字段");
            };
            wrapper.orderBy(true, sort.ascending(), column);
        }
        wrapper.orderBy(true, sort == LedgerSort.DATE_ASC, IncomeEntity::getIncomeDate);
        QueryOrder.ascNullsFirst(wrapper, IncomeEntity::getIncomeTypeId);
        wrapper.orderByDesc(IncomeEntity::getId);
        Page<IncomeEntity> details = baseMapper.selectPage(new Page<>(page, pageSize, false), wrapper);
        result.setItems(RecordApiConvertor.INSTANCE.toIncomeVOList(details.getRecords()));
        return result;
    }

    @Override
    public boolean createForUser(long userId, IncomeEntity entity) {
        LocalDateTime now = LocalDateTime.now();
        entity.setId(null);
        entity.setUserId(userId);
        entity.setIsDeleted(0);
        entity.setCreateUser(userId);
        entity.setCreateTime(now);
        entity.setUpdateUser(userId);
        entity.setUpdateTime(now);
        return baseMapper.insert(entity) > 0;
    }

    @Override
    public boolean updateForUser(long userId, long incomeId, IncomeUpdateReq request) {
        var entity = RecordApiConvertor.INSTANCE.fromIncomeUpdateReq(request);
        entity.setId(incomeId);
        entity.setUserId(null);
        entity.setUpdateUser(userId);
        entity.setUpdateTime(LocalDateTime.now());
        LambdaUpdateWrapper<IncomeEntity> wrapper = new LambdaUpdateWrapper<>();
        wrapper.set(request.hasField("remark") && entity.getRemark() == null, IncomeEntity::getRemark, null);
        wrapper.set(request.hasField("taxAmount") && entity.getTaxAmount() == null, IncomeEntity::getTaxAmount, null);
        wrapper.eq(IncomeEntity::getId, incomeId);
        wrapper.eq(IncomeEntity::getUserId, userId);
        return baseMapper.update(entity, wrapper) > 0;
    }

    @Override
    public boolean deleteForUser(long userId, long incomeId) {
        LambdaQueryWrapper<IncomeEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(IncomeEntity::getId, incomeId);
        wrapper.eq(IncomeEntity::getUserId, userId);
        return baseMapper.delete(wrapper) > 0;
    }

    @Override
    public List<IncStaticByYearVO> statisticsByYear(long userId) {
        List<IncStaByYearVO> list = baseMapper.statisticsByYear(userId);
        Map<Long, String> dictMap = incomeTypeNames(userId);
        Map<Integer, List<IncStaByYearVO>> grouped =
                list.stream().collect(Collectors.groupingBy(IncStaByYearVO::getYear));
        List<IncStaticByYearVO> result = new ArrayList<>();
        for (Map.Entry<Integer, List<IncStaByYearVO>> entry : grouped.entrySet()) {
            IncStaticByYearVO year = new IncStaticByYearVO();
            year.setYear(entry.getKey());
            List<IncStaByYearVO> detail = entry.getValue();
            detail.forEach(item -> item.setTypeName(dictMap.getOrDefault(item.getTypeId(), "未命名分类")));
            year.setDetail(detail);
            result.add(year);
        }
        return result;
    }

    @Override
    public List<IncStaticByYearVO> statisticsByMonth(long userId) {
        List<IncStaByYearVO> list = baseMapper.statisticsByMonth(userId);
        Map<Long, String> dictMap = incomeTypeNames(userId);
        Map<String, List<IncStaByYearVO>> grouped = list.stream()
                .collect(Collectors.groupingBy(item -> item.getYear() + "-" + String.format("%02d", item.getMonth())));
        List<IncStaticByYearVO> result = new ArrayList<>();
        for (Map.Entry<String, List<IncStaByYearVO>> entry : grouped.entrySet()) {
            IncStaticByYearVO month = new IncStaticByYearVO();
            String[] yearMonth = entry.getKey().split("-");
            month.setYear(Integer.parseInt(yearMonth[0]));
            month.setMonth(Integer.parseInt(yearMonth[1]));
            List<IncStaByYearVO> detail = entry.getValue();
            detail.forEach(item -> item.setTypeName(dictMap.getOrDefault(item.getTypeId(), "未命名分类")));
            month.setDetail(detail);
            result.add(month);
        }
        return result;
    }

    private Map<Long, String> incomeTypeNames(long userId) {
        List<UserDictDataEntity> dictDataList =
                userDictDataService.listUserVisibleDictData(userId, DictTypeEnum.INCOME_TYPE.getValue());
        return dictDataList.stream()
                .filter(row -> row.getDictLabel() != null && !row.getDictLabel().isBlank())
                .collect(Collectors.toMap(UserDictDataEntity::getId, UserDictDataEntity::getDictLabel));
    }
}
