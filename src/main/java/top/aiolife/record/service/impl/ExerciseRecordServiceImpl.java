package top.aiolife.record.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.NavigableMap;
import java.util.TreeMap;
import java.util.stream.Collectors;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.mybatis.IlikeQuery;
import top.aiolife.core.mybatis.QueryLimit;
import top.aiolife.core.resq.PageResp;
import top.aiolife.core.util.SysUtil;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.IExerciseRecordMapper;
import top.aiolife.record.pojo.dto.ExerciseStatisticsDTO;
import top.aiolife.record.pojo.dto.ExerciseTypeUsageDTO;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.query.ExerciseRecordQuery;
import top.aiolife.record.pojo.query.ExerciseStatisticsQuery;
import top.aiolife.record.pojo.req.ExerciseRecordUpdateReq;
import top.aiolife.record.pojo.vo.ExerciseDashboardDayVO;
import top.aiolife.record.pojo.vo.ExerciseDashboardItemVO;
import top.aiolife.record.pojo.vo.ExerciseDashboardSummaryVO;
import top.aiolife.record.pojo.vo.ExerciseDashboardTrendPointVO;
import top.aiolife.record.pojo.vo.ExerciseStatisticsPointVO;
import top.aiolife.record.pojo.vo.ExerciseTypeVO;
import top.aiolife.record.service.IExerciseRecordService;
import top.aiolife.record.service.UserDictDataService;

/**
 * 运动记录Service实现类
 *
 * @author Lys
 * @date 2025-11-29 18:40
 */
@Service
public class ExerciseRecordServiceImpl extends ServiceImpl<IExerciseRecordMapper, ExerciseRecordEntity>
        implements IExerciseRecordService {

    private static final ZoneId EXERCISE_ZONE = ZoneId.of("Asia/Shanghai");
    private final UserDictDataService userDictDataService;

    public ExerciseRecordServiceImpl(UserDictDataService userDictDataService) {
        this.userDictDataService = userDictDataService;
    }

    @Override
    public int countTodayExerciseTypes(Long userId) {
        LocalDate today = LocalDate.now(EXERCISE_ZONE);
        return (int) this.lambdaQuery()
                .eq(ExerciseRecordEntity::getUserId, userId)
                .eq(ExerciseRecordEntity::getExerciseDate, today)
                .select(ExerciseRecordEntity::getExerciseTypeId)
                .list()
                .stream()
                .map(ExerciseRecordEntity::getExerciseTypeId)
                .distinct()
                .count();
    }

    @Override
    public int getConsecutiveExerciseDays(Long userId) {
        LocalDate today = LocalDate.now(EXERCISE_ZONE);
        List<LocalDate> dates = baseMapper.selectExerciseDaysThrough(userId, today);
        if (dates.isEmpty()) {
            return 0;
        }
        LocalDate lastDate = dates.get(0);

        // 如果最后一次运动不是今天也不是昨天，则连续天数为0
        if (!lastDate.equals(today) && !lastDate.equals(today.minusDays(1))) {
            return 0;
        }

        int streak = 0;
        LocalDate expectedDate = lastDate;
        for (LocalDate date : dates) {
            if (date.equals(expectedDate)) {
                streak++;
                expectedDate = expectedDate.minusDays(1);
            } else {
                break;
            }
        }

        return streak;
    }

    @Override
    public ExerciseDashboardSummaryVO getDashboardSummary(Long userId, LocalDate lastDate, int limit) {
        // lastDate 是上一页最早日期的前一天，包含游标当天，避免连续日期被跳过。
        LocalDate cursor = lastDate != null ? lastDate : LocalDate.now();
        List<LocalDate> dates = baseMapper.selectDashboardDates(userId, cursor, limit + 1);
        boolean hasMore = dates.size() > limit;
        if (hasMore) {
            dates = dates.subList(0, limit);
        }
        // 先按日期分页，再完整聚合整天的数据，避免原始记录 LIMIT 截断同一天。
        Map<LocalDate, Map<Long, Integer>> groupedByDate = new LinkedHashMap<>();
        if (!dates.isEmpty()) {
            for (ExerciseStatisticsDTO record : baseMapper.selectDashboardTotals(userId, dates)) {
                groupedByDate
                        .computeIfAbsent(record.getExerciseDate(), k -> new LinkedHashMap<>())
                        .put(record.getExerciseTypeId(), record.getExerciseCount());
            }
        }

        // 收集需要查字典的运动类型 id
        List<Long> typeIds = dates.stream()
                .flatMap(d -> groupedByDate.get(d).keySet().stream())
                .distinct()
                .toList();
        Map<Long, UserDictDataEntity> dictMap = lookupDictMap(userId, typeIds);

        // 构建同类型运动日历史，用于增减对比和最近五次趋势
        Map<Long, NavigableMap<LocalDate, Integer>> prevHistoryByType =
                buildPrevHistory(userId, typeIds, dates, groupedByDate);

        ExerciseDashboardSummaryVO result = new ExerciseDashboardSummaryVO();
        List<ExerciseDashboardDayVO> dayList = new ArrayList<>(dates.size());
        for (LocalDate date : dates) {
            ExerciseDashboardDayVO dayVO = new ExerciseDashboardDayVO();
            dayVO.setDate(date);
            Map<Long, Integer> typeMap = groupedByDate.get(date);
            List<ExerciseDashboardItemVO> items = new ArrayList<>(typeMap.size());
            for (Map.Entry<Long, Integer> entry : typeMap.entrySet()) {
                ExerciseDashboardItemVO item = new ExerciseDashboardItemVO();
                Long typeId = entry.getKey();
                int count = entry.getValue();
                item.setExerciseTypeId(typeId);
                item.setCount(count);
                UserDictDataEntity dict = dictMap.get(typeId);
                if (dict != null) {
                    item.setTypeLabel(dict.getDictLabel());
                    item.setIcon(dict.getIcon());
                    item.setColor(dict.getColor());
                } else {
                    item.setTypeLabel("其他");
                }
                attachPrevDelta(item, date, count, prevHistoryByType.get(typeId));
                List<ExerciseDashboardTrendPointVO> trend = new ArrayList<>(5);
                prevHistoryByType.get(typeId).tailMap(date, true).entrySet().stream()
                        .limit(5)
                        .forEach(point ->
                                trend.add(new ExerciseDashboardTrendPointVO(point.getKey(), point.getValue())));
                Collections.reverse(trend);
                item.setTrend(trend);
                items.add(item);
            }
            // 子项按 count 降序展示
            items.sort(
                    Comparator.comparingInt(ExerciseDashboardItemVO::getCount).reversed());
            dayVO.setItems(items);
            dayVO.setTotalCount(items.size() == 1 ? items.getFirst().getCount() : null);
            dayList.add(dayVO);
        }
        result.setDays(dayList);
        result.setHasMore(hasMore);
        result.setLastDate(hasMore ? dates.get(dates.size() - 1).minusDays(1) : null);
        return result;
    }

    private List<UserDictDataEntity> allTypes(long userId) {
        return userDictDataService.listUserVisibleDictData(userId, DictTypeEnum.EXERCISE_TYPE.getValue(), true);
    }

    @Override
    public List<ExerciseTypeVO> listTypes(long userId) {
        var types = allTypes(userId);
        var roots = types.stream()
                .filter(row -> row.getParentId() == null && !Integer.valueOf(0).equals(row.getIsEnabled()))
                .map(UserDictDataEntity::getId)
                .collect(Collectors.toSet());
        var usage = baseMapper.selectTypeUsage(userId).stream()
                .collect(Collectors.toMap(ExerciseTypeUsageDTO::getExerciseTypeId, item -> item));
        return types.stream()
                .map(row -> {
                    boolean enabled = !Integer.valueOf(0).equals(row.getIsEnabled())
                            && (row.getParentId() == null || roots.contains(row.getParentId()));
                    var rank = usage.get(row.getId());
                    return new ExerciseTypeVO(
                            row.getId(),
                            row.getParentId(),
                            row.getDictLabel(),
                            row.getIcon(),
                            row.getColor(),
                            enabled ? 1 : 0,
                            row.getExtraData(),
                            rank == null ? null : rank.getRecentRank(),
                            rank == null ? null : rank.getFrequentRank());
                })
                .toList();
    }

    /** 一级筛选包含其下的启用及停用项目，具体项目仍按原 ID 精确查询。 */
    private List<Long> filterTypeIds(long userId, Long typeId) {
        if (typeId == null) {
            return null;
        }
        List<Long> children = allTypes(userId).stream()
                .filter(row -> typeId.equals(row.getParentId()))
                .map(UserDictDataEntity::getId)
                .toList();
        return children.isEmpty() ? List.of(typeId) : children;
    }

    @Override
    public PageResp<ExerciseRecordEntity> pageForUser(
            long userId, ExerciseRecordQuery filters, int page, int pageSize) {
        LambdaQueryWrapper<ExerciseRecordEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExerciseRecordEntity::getUserId, userId);
        if (filters != null) {
            if (filters.getExerciseTypeId() != null) {
                wrapper.in(ExerciseRecordEntity::getExerciseTypeId, filterTypeIds(userId, filters.getExerciseTypeId()));
            }
            wrapper.ge(filters.getStartDate() != null, ExerciseRecordEntity::getExerciseDate, filters.getStartDate());
            wrapper.le(filters.getEndDate() != null, ExerciseRecordEntity::getExerciseDate, filters.getEndDate());
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(filters.getDescription()),
                    filters.getDescription(),
                    ExerciseRecordEntity::getDescription);
        }
        wrapper.orderByDesc(ExerciseRecordEntity::getExerciseDate, ExerciseRecordEntity::getId);
        Page<ExerciseRecordEntity> result = baseMapper.selectPage(new Page<>(page, pageSize), wrapper);
        return PageResp.of(result.getRecords(), result.getTotal());
    }

    @Override
    @Transactional
    public boolean createForUser(long userId, ExerciseRecordEntity entity) {
        userDictDataService.requireExerciseTypes(userId, Collections.singletonList(entity.getExerciseTypeId()));
        entity.setId(null);
        entity.setUserId(userId);
        entity.fillCreateCommonField(userId);
        return baseMapper.insert(entity) > 0;
    }

    @Override
    @Transactional
    public boolean updateForUser(long userId, long id, ExerciseRecordUpdateReq request) {
        if (request.getExerciseTypeId() != null) {
            userDictDataService.requireExerciseTypes(userId, List.of(request.getExerciseTypeId()));
        }
        var entity = RecordApiConvertor.INSTANCE.fromExerciseRecordUpdateReq(request);
        entity.fillUpdateCommonField(userId);
        var wrapper = new LambdaUpdateWrapper<ExerciseRecordEntity>();
        wrapper.set(
                request.hasField("description") && request.getDescription() == null,
                ExerciseRecordEntity::getDescription,
                null);
        wrapper.eq(ExerciseRecordEntity::getId, id);
        wrapper.eq(ExerciseRecordEntity::getUserId, userId);
        if (baseMapper.update(entity, wrapper) != 1) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "运动记录不存在或已删除");
        }
        return true;
    }

    @Override
    @Transactional
    public void deleteForUser(long userId, List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return;
        }
        baseMapper.delete(new LambdaQueryWrapper<ExerciseRecordEntity>()
                .eq(ExerciseRecordEntity::getUserId, userId)
                .in(ExerciseRecordEntity::getId, ids));
    }

    @Override
    public ExerciseRecordEntity getOwnedOrNull(long userId, long id) {
        return baseMapper.selectOne(new LambdaQueryWrapper<ExerciseRecordEntity>()
                .eq(ExerciseRecordEntity::getUserId, userId)
                .eq(ExerciseRecordEntity::getId, id));
    }

    @Override
    public List<ExerciseStatisticsPointVO> statisticsSummary(long userId, ExerciseStatisticsQuery filters) {
        var query = filters == null ? new ExerciseStatisticsQuery() : filters;
        return baseMapper.selectStatisticsSummary(userId, query, filterTypeIds(userId, query.getExerciseTypeId()));
    }

    @Override
    public List<ExerciseRecordEntity> statisticsList(long userId, ExerciseStatisticsQuery filters) {
        return baseMapper.selectList(statisticsWrapper(userId, filters));
    }

    @Override
    public List<ExerciseStatisticsDTO> lightStatistics(long userId, ExerciseStatisticsQuery filters) {
        return baseMapper.selectList(statisticsWrapper(userId, filters)).stream()
                .map(entity -> {
                    ExerciseStatisticsDTO dto = new ExerciseStatisticsDTO();
                    dto.setExerciseTypeId(entity.getExerciseTypeId());
                    dto.setExerciseDate(entity.getExerciseDate());
                    dto.setExerciseCount(entity.getExerciseCount());
                    dto.setDescription(entity.getDescription());
                    return dto;
                })
                .collect(Collectors.toList());
    }

    /** 统计明细与轻量明细共用筛选：无筛选时取最近一年，最多返回 1000 条。 */
    private LambdaQueryWrapper<ExerciseRecordEntity> statisticsWrapper(long userId, ExerciseStatisticsQuery filters) {
        LambdaQueryWrapper<ExerciseRecordEntity> wrapper = new LambdaQueryWrapper<>();
        wrapper.eq(ExerciseRecordEntity::getUserId, userId);
        if (filters != null && filters.hasFilters()) {
            if (filters.getExerciseTypeId() != null) {
                wrapper.in(ExerciseRecordEntity::getExerciseTypeId, filterTypeIds(userId, filters.getExerciseTypeId()));
            }
            IlikeQuery.anyOf(
                    wrapper,
                    SysUtil.isNotEmpty(filters.getDescription()),
                    filters.getDescription(),
                    ExerciseRecordEntity::getDescription);
            if (SysUtil.isNotEmpty(filters.getStartDate())) {
                wrapper.ge(ExerciseRecordEntity::getExerciseDate, LocalDate.parse(filters.getStartDate()));
            }
            if (SysUtil.isNotEmpty(filters.getEndDate())) {
                wrapper.le(ExerciseRecordEntity::getExerciseDate, LocalDate.parse(filters.getEndDate()));
            }
        } else {
            wrapper.ge(ExerciseRecordEntity::getExerciseDate, LocalDate.now().minusYears(1));
        }
        wrapper.orderByDesc(ExerciseRecordEntity::getExerciseDate, ExerciseRecordEntity::getId);
        return QueryLimit.rows(wrapper, 1000);
    }

    /**
     * 为页面中出现的运动类型构建历史次数索引：
     * - 页面日期之前的记录：从 DB 单次查询后按 (typeId, date) 聚合
     * - 页面内更早日期的记录：直接复用已聚合的 groupedByDate（用于在同页靠前日期的 prev）
     * 返回的 Map 按日期降序排列，便于通过 tailMap(date, false) 取到「严格小于当前行日期」的最新一条
     */
    private Map<Long, NavigableMap<LocalDate, Integer>> buildPrevHistory(
            Long userId,
            List<Long> typeIds,
            List<LocalDate> pageDates,
            Map<LocalDate, Map<Long, Integer>> groupedByDate) {
        Map<Long, NavigableMap<LocalDate, Integer>> result = new HashMap<>();
        if (typeIds.isEmpty() || pageDates.isEmpty()) {
            return result;
        }
        LocalDate oldestPageDate = pageDates.get(pageDates.size() - 1);

        // 每个类型取四个完整的历史运动日，稀疏记录也能跨页补足趋势。
        List<ExerciseStatisticsDTO> historyRecords = baseMapper.selectDashboardHistory(userId, typeIds, oldestPageDate);
        for (ExerciseStatisticsDTO r : historyRecords) {
            result.computeIfAbsent(r.getExerciseTypeId(), k -> new TreeMap<>(Comparator.reverseOrder()))
                    .put(r.getExerciseDate(), r.getExerciseCount());
        }

        // 并入页面内的聚合数据，让较新的记录引用同页更早的运动日。
        for (LocalDate date : pageDates) {
            Map<Long, Integer> typeMap = groupedByDate.get(date);
            if (typeMap == null) {
                continue;
            }
            for (Map.Entry<Long, Integer> e : typeMap.entrySet()) {
                result.computeIfAbsent(e.getKey(), k -> new TreeMap<>(Comparator.reverseOrder()))
                        .merge(date, e.getValue(), Integer::sum);
            }
        }
        return result;
    }

    /**
     * 填写上一次运动的次数、差值和差值百分比
     */
    private void attachPrevDelta(
            ExerciseDashboardItemVO item, LocalDate date, int count, NavigableMap<LocalDate, Integer> history) {
        if (history == null) {
            return;
        }
        // 严格小于当前行日期的最近一条；history 自身按日期降序，tailMap(..., false).firstEntry() 即为目标
        NavigableMap<LocalDate, Integer> tail = history.tailMap(date, false);
        if (tail.isEmpty()) {
            return;
        }
        Map.Entry<LocalDate, Integer> earliest = tail.firstEntry();
        int prevCount = earliest.getValue() == null ? 0 : earliest.getValue();
        item.setPrevDate(earliest.getKey());
        item.setPrevCount(prevCount);
        item.setDeltaCount(count - prevCount);
        if (prevCount > 0) {
            item.setDeltaPercent((int) Math.round((count - prevCount) * 100.0 / prevCount));
        }
        // 上次为零时仅返回绝对增减，不计算百分比。
    }

    private Map<Long, UserDictDataEntity> lookupDictMap(Long userId, List<Long> typeIds) {
        if (typeIds.isEmpty()) {
            return Map.of();
        }
        List<UserDictDataEntity> dicts = allTypes(userId);
        Map<Long, UserDictDataEntity> map = new HashMap<>(dicts.size());
        for (UserDictDataEntity dict : dicts) {
            if (dict.getId() != null) {
                map.put(dict.getId(), dict);
            }
        }
        return map;
    }
}
