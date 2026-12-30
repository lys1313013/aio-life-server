package top.aiolife.record.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.crypto.digest.DigestUtil;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import jakarta.annotation.Resource;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.cache.CacheManager;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.id.IdCodec;
import top.aiolife.core.mybatis.QueryLimit;
import top.aiolife.record.convertor.RecordApiConvertor;
import top.aiolife.record.convertor.TimeRecordConvertor;
import top.aiolife.record.enums.DictTypeEnum;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.entity.MovieEntity;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.pojo.entity.TimeRecordEntity;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.entity.UserDictDataEntity;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;
import top.aiolife.record.pojo.enums.RelateTypeEnum;
import top.aiolife.record.pojo.query.TimeWeekQuery;
import top.aiolife.record.pojo.req.ExerciseRecordReq;
import top.aiolife.record.pojo.req.TimeRecordReq;
import top.aiolife.record.pojo.vo.RecommendNextVO;
import top.aiolife.record.pojo.vo.TimeRecordDateRangeVO;
import top.aiolife.record.pojo.vo.TimeRecordExerciseVO;
import top.aiolife.record.pojo.vo.TimeRecordListVO;
import top.aiolife.record.pojo.vo.TimeRecordVO;
import top.aiolife.record.service.IExerciseRecordService;
import top.aiolife.record.service.IMovieService;
import top.aiolife.record.service.IReadRecordService;
import top.aiolife.record.service.ITimeRecordService;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.TimeRecordDayCache;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.system.service.IWorkCalendarService;

/**
 * 时间记录Service实现类
 *
 * @author Lys
 * @date 2026-01-10 23:55
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TimeRecordServiceImpl extends ServiceImpl<ITimeRecordMapper, TimeRecordEntity>
        implements ITimeRecordService {

    @Resource(name = "cacheManager")
    private CacheManager timeRecordCacheManager;

    private final ITimeRecordMapper timeRecordMapper;
    private final IExerciseRecordService exerciseRecordService;
    private final IReadRecordService readRecordService;
    private final IMovieService movieService;
    private final IWorkCalendarService workCalendarService;
    private final TimeRecordDayCache timeRecordDayCache;
    private final ITimeTrackerCategoryService timeTrackerCategoryService;
    private final SecondaryLockGuard secondaryLockGuard;
    private final UserDictDataService userDictDataService;

    @Override
    public List<TimeRecordListVO> queryDay(long userId, LocalDate date) {
        return timeRecordDayCache.queryDay(userId, date);
    }

    @Override
    public List<TimeRecordEntity> listByDateRange(long userId, TimeWeekQuery condition) {
        LambdaQueryWrapper<TimeRecordEntity> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.select(
                TimeRecordEntity::getId,
                TimeRecordEntity::getCategoryId,
                TimeRecordEntity::getDate,
                TimeRecordEntity::getStartMinute,
                TimeRecordEntity::getEndMinute,
                TimeRecordEntity::getTitle,
                TimeRecordEntity::getRelateId,
                TimeRecordEntity::getRelateType);
        lambdaQueryWrapper.eq(TimeRecordEntity::getUserId, userId);
        lambdaQueryWrapper.between(TimeRecordEntity::getDate, condition.getStartDate(), condition.getEndDate());
        lambdaQueryWrapper.orderByDesc(TimeRecordEntity::getUpdateTime);
        return this.list(lambdaQueryWrapper);
    }

    @Override
    public List<TimeRecordDateRangeVO> queryByDateRangeForAI(long userId, LocalDate startDate, LocalDate endDate) {
        LambdaQueryWrapper<TimeRecordEntity> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.select(
                TimeRecordEntity::getId,
                TimeRecordEntity::getCategoryId,
                TimeRecordEntity::getDate,
                TimeRecordEntity::getStartMinute,
                TimeRecordEntity::getEndMinute,
                TimeRecordEntity::getTitle,
                TimeRecordEntity::getDescription);
        lambdaQueryWrapper.eq(TimeRecordEntity::getUserId, userId);
        lambdaQueryWrapper.between(TimeRecordEntity::getDate, startDate, endDate);
        lambdaQueryWrapper.orderByDesc(TimeRecordEntity::getUpdateTime);
        List<TimeRecordEntity> list = this.list(lambdaQueryWrapper);
        List<TimeRecordDateRangeVO> voList = TimeRecordConvertor.INSTANCE.toDateRangeVOList(list);

        Set<Long> categoryIds = list.stream()
                .map(TimeRecordEntity::getCategoryId)
                .filter(id -> id != null)
                .collect(Collectors.toSet());

        Map<Long, String> categoryNameMap = Collections.emptyMap();
        if (!categoryIds.isEmpty()) {
            categoryNameMap = timeTrackerCategoryService
                    .list(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                            .in(TimeTrackerCategoryEntity::getId, categoryIds)
                            .and(w -> w.eq(TimeTrackerCategoryEntity::getUserId, userId)
                                    .or()
                                    .isNull(TimeTrackerCategoryEntity::getUserId)))
                    .stream()
                    .collect(Collectors.toMap(TimeTrackerCategoryEntity::getId, TimeTrackerCategoryEntity::getName));
        }

        for (int i = 0; i < voList.size(); i++) {
            Long categoryId = list.get(i).getCategoryId();
            if (categoryId != null && categoryNameMap.containsKey(categoryId)) {
                voList.get(i).setCategoryName(categoryNameMap.get(categoryId));
            }
            if ("".equals(list.get(i).getTitle())) {
                voList.get(i).setTitle(null);
            }
        }

        fillExerciseDetails(userId, list, voList);

        // 按日期和时间从晚到早排序
        voList.sort(Comparator.comparing(TimeRecordDateRangeVO::getDate, Comparator.reverseOrder())
                .thenComparing(TimeRecordDateRangeVO::getStartMinute, Comparator.reverseOrder()));

        return voList;
    }

    /**
     * 批量填充运动明细，仅向 AI 接口暴露运动名称和次数。
     */
    private void fillExerciseDetails(long userId, List<TimeRecordEntity> records, List<TimeRecordDateRangeVO> voList) {
        Set<Long> timeRecordIds = records.stream()
                .map(TimeRecordEntity::getId)
                .filter(Objects::nonNull)
                .collect(Collectors.toSet());
        if (timeRecordIds.isEmpty()) {
            return;
        }

        List<ExerciseRecordEntity> exerciseRecords = exerciseRecordService
                .lambdaQuery()
                .select(
                        ExerciseRecordEntity::getTimeRecordId,
                        ExerciseRecordEntity::getExerciseTypeId,
                        ExerciseRecordEntity::getExerciseCount)
                .eq(ExerciseRecordEntity::getUserId, userId)
                .in(ExerciseRecordEntity::getTimeRecordId, timeRecordIds)
                .list();
        if (exerciseRecords.isEmpty()) {
            return;
        }

        Map<Long, String> exerciseNameMap =
                userDictDataService
                        .listUserVisibleDictData(userId, DictTypeEnum.EXERCISE_TYPE.getValue(), true)
                        .stream()
                        .filter(dict -> dict.getId() != null && dict.getDictLabel() != null)
                        .collect(Collectors.toMap(
                                UserDictDataEntity::getId,
                                UserDictDataEntity::getDictLabel,
                                (existing, replacement) -> replacement));

        Map<Long, List<TimeRecordExerciseVO>> exercisesByTimeRecordId = exerciseRecords.stream()
                .collect(Collectors.groupingBy(
                        ExerciseRecordEntity::getTimeRecordId,
                        Collectors.mapping(
                                exercise -> new TimeRecordExerciseVO(
                                        exerciseNameMap.getOrDefault(exercise.getExerciseTypeId(), "未知运动"),
                                        exercise.getExerciseCount()),
                                Collectors.toList())));

        for (int i = 0; i < records.size(); i++) {
            List<TimeRecordExerciseVO> exercises =
                    exercisesByTimeRecordId.get(records.get(i).getId());
            if (exercises != null && !exercises.isEmpty()) {
                voList.get(i).setExercises(exercises);
            }
        }
    }

    @Override
    public TimeRecordVO getDetail(long userId, Long id) {
        LambdaQueryWrapper<TimeRecordEntity> lambdaQueryWrapper = new LambdaQueryWrapper<>();
        lambdaQueryWrapper.eq(TimeRecordEntity::getId, id);
        lambdaQueryWrapper.eq(TimeRecordEntity::getUserId, userId);
        TimeRecordEntity entity = this.getOne(lambdaQueryWrapper);
        if (entity == null) {
            return null;
        }

        TimeRecordVO vo = new TimeRecordVO();
        BeanUtil.copyProperties(entity, vo);

        List<ExerciseRecordEntity> exercises = exerciseRecordService
                .lambdaQuery()
                .eq(ExerciseRecordEntity::getTimeRecordId, id)
                .eq(ExerciseRecordEntity::getUserId, userId)
                .orderByAsc(ExerciseRecordEntity::getId)
                .list();
        vo.setExercises(RecordApiConvertor.INSTANCE.toExerciseRecordVOList(exercises));
        vo.setExerciseVersion(exerciseVersion(id, exercises));

        return vo;
    }

    /** 详情与加锁查询都按 ID 升序。使用实际业务值，避免审计时间精度或同秒多次更新造成漏检。 */
    private static String exerciseVersion(Long timeRecordId, List<ExerciseRecordEntity> exercises) {
        var snapshot = new StringBuilder().append(timeRecordId);
        for (var row : exercises) {
            String description = row.getDescription();
            snapshot.append('|')
                    .append(row.getId())
                    .append(':')
                    .append(row.getExerciseTypeId())
                    .append(':')
                    .append(row.getExerciseDate())
                    .append(':')
                    .append(row.getExerciseCount())
                    .append(':')
                    .append(description == null ? -1 : description.length())
                    .append(':');
            if (description != null) {
                snapshot.append(description);
            }
        }
        return DigestUtil.sha256Hex(snapshot.toString());
    }

    @Override
    public Integer findLatestEndMinute(long userId, LocalDate date) {
        TimeRecordEntity lastRecord = QueryLimit.rows(
                        this.lambdaQuery()
                                .select(TimeRecordEntity::getEndMinute)
                                .eq(TimeRecordEntity::getUserId, userId)
                                .eq(TimeRecordEntity::getDate, date)
                                .orderByDesc(TimeRecordEntity::getEndMinute),
                        1)
                .one();
        return lastRecord == null ? null : lastRecord.getEndMinute();
    }

    /** 日期修改需要清理新旧两天；直接访问缓存，避免同类调用使注解失效。 */
    private void invalidateDayCache(long userId, LocalDate... dates) {
        Runnable invalidate = () -> {
            for (LocalDate date :
                    Arrays.stream(dates).filter(Objects::nonNull).distinct().toList()) {
                try {
                    var cache = timeRecordCacheManager.getCache(TimeRecordDayCache.CACHE_NAME);
                    if (cache != null) {
                        cache.evict(userId + ":" + date);
                    }
                } catch (RuntimeException exception) {
                    log.warn("Time record cache eviction failed: userId={}, date={}", userId, date, exception);
                }
            }
        };
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    invalidate.run();
                }
            });
        } else {
            invalidate.run();
        }
    }

    private void validateCategory(Long categoryId, long userId, boolean existingCategory) {
        if (categoryId == null) {
            return;
        }
        boolean allowed = timeTrackerCategoryService.count(new LambdaQueryWrapper<TimeTrackerCategoryEntity>()
                        .eq(TimeTrackerCategoryEntity::getId, categoryId)
                        .and(w -> w.eq(TimeTrackerCategoryEntity::getUserId, userId)
                                .or()
                                .isNull(TimeTrackerCategoryEntity::getUserId)))
                > 0;
        if (!allowed) {
            throw new IllegalArgumentException("分类不存在或无权使用");
        }
        if (!existingCategory
                && timeTrackerCategoryService.listUserVisibleCategories(userId).stream()
                        .noneMatch(c -> Objects.equals(c.getId(), categoryId))) {
            throw new IllegalArgumentException("分类或上级分类已停用，请重新选择");
        }
    }

    private void updateRelateStatusIfNecessary(TimeRecordEntity entity, long userId) {
        if (entity.getRelateId() != null && entity.getRelateType() != null) {
            log.info("Check relate status, type: {}, id: {}", entity.getRelateType(), entity.getRelateId());
            if (entity.getRelateType().equals(RelateTypeEnum.READ.getValue())) {
                readRecordService.update(new LambdaUpdateWrapper<ReadRecordEntity>()
                        .eq(ReadRecordEntity::getId, entity.getRelateId())
                        .eq(ReadRecordEntity::getUserId, userId)
                        .eq(ReadRecordEntity::getStatus, ProgressStatusEnum.NOT_STARTED)
                        .set(ReadRecordEntity::getStatus, ProgressStatusEnum.IN_PROGRESS)
                        .set(ReadRecordEntity::getUpdateUser, userId)
                        .set(ReadRecordEntity::getUpdateTime, LocalDateTime.now()));
            } else if (entity.getRelateType().equals(RelateTypeEnum.MOVIE.getValue())) {
                movieService.update(new LambdaUpdateWrapper<MovieEntity>()
                        .eq(MovieEntity::getId, entity.getRelateId())
                        .eq(MovieEntity::getUserId, userId)
                        .eq(MovieEntity::getStatus, ProgressStatusEnum.NOT_STARTED)
                        .set(MovieEntity::getStatus, ProgressStatusEnum.IN_PROGRESS)
                        .set(MovieEntity::getUpdateUser, userId)
                        .set(MovieEntity::getUpdateTime, LocalDateTime.now()));
            }
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public String saveTimeRecord(long userId, TimeRecordReq timeRecordReq) {
        TimeRecordEntity entity = TimeRecordConvertor.INSTANCE.Req2Entity(timeRecordReq);
        // 新增时始终由服务端生成 ID。
        entity.setId(null);
        validateRelate(entity, userId);
        if (entity.getDate() == null) {
            entity.setDate(LocalDate.now());
        }
        List<ExerciseRecordReq> exerciseRecordReqs = validatedExercises(timeRecordReq.getExercises());

        if (!exerciseRecordReqs.isEmpty()) {
            userDictDataService.requireExerciseTypes(
                    userId,
                    exerciseRecordReqs.stream()
                            .map(ExerciseRecordReq::getExerciseTypeId)
                            .toList());
        }
        validateCategory(entity.getCategoryId(), userId, false);
        entity.setUserId(userId);
        entity.setCreateUser(userId);
        entity.setUpdateUser(userId);
        entity.setCreateTime(LocalDateTime.now());
        entity.setUpdateTime(LocalDateTime.now());
        entity.setIsDeleted(0);

        calculateDuration(entity);

        if (!this.save(entity)) {
            throw new IllegalStateException("保存时间记录失败");
        }
        updateRelateStatusIfNecessary(entity, userId);

        if (!exerciseRecordReqs.isEmpty()) {
            List<ExerciseRecordEntity> validExercises = new ArrayList<>();
            for (ExerciseRecordReq exerciseReq : exerciseRecordReqs) {
                ExerciseRecordEntity exercise = new ExerciseRecordEntity();
                exercise.setUserId(userId);
                exercise.setTimeRecordId(entity.getId());
                exercise.fillCreateCommonField(userId);
                exercise.setExerciseDate(entity.getDate());
                exercise.setExerciseTypeId(exerciseReq.getExerciseTypeId());
                exercise.setExerciseCount(Objects.requireNonNullElse(exerciseReq.getExerciseCount(), 0));
                exercise.setDescription(exerciseReq.getDescription());
                validExercises.add(exercise);
            }
            if (!exerciseRecordService.saveBatch(validExercises)) {
                throw new IllegalStateException("新增运动记录失败");
            }
        }
        invalidateDayCache(userId, entity.getDate());
        return IdCodec.encode(entity.getId());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTimeRecord(long userId, TimeRecordReq timeRecordReq) {
        updateTimeRecord(userId, timeRecordReq, true);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void updateTimeRecordFields(long userId, TimeRecordReq timeRecordReq) {
        updateTimeRecord(userId, timeRecordReq, false);
    }

    private void updateTimeRecord(long userId, TimeRecordReq timeRecordReq, boolean restUpdate) {
        if (restUpdate && timeRecordReq.hasField("relateType") != timeRecordReq.hasField("relateId")) {
            throw new IllegalArgumentException("关联业务类型和关联业务ID必须同时提交");
        }
        boolean replaceExercises = restUpdate && timeRecordReq.hasField("exercises");
        TimeRecordEntity entity = TimeRecordConvertor.INSTANCE.Req2Entity(timeRecordReq);
        entity.setId(IdCodec.decode(timeRecordReq.getId()));
        if (timeRecordReq.getCategoryId() != null) {
            entity.setCategoryId(IdCodec.decode(timeRecordReq.getCategoryId()));
        }
        validateRelate(entity, userId);
        var exercises = replaceExercises ? validatedExercises(timeRecordReq.getExercises()) : null;

        TimeRecordEntity existing = timeRecordMapper.lockOwned(entity.getId(), userId);
        if (existing == null) {
            throw new RuntimeException("记录不存在或无权限");
        }
        List<ExerciseRecordEntity> lockedExercises = List.of();
        if (replaceExercises) {
            String version = timeRecordReq.getExerciseVersion();
            if (version == null || version.isBlank()) {
                throw new IllegalArgumentException("请先读取时迹详情并提交运动明细版本");
            }
            lockedExercises = timeRecordMapper.lockExercises(existing.getId(), userId);
            if (!version.equals(exerciseVersion(existing.getId(), lockedExercises))) {
                throw new ResponseStatusException(HttpStatus.CONFLICT, "运动明细已变更，请重新打开时迹并核对后再保存");
            }
        }
        validateCategory(
                entity.getCategoryId(), userId, Objects.equals(entity.getCategoryId(), existing.getCategoryId()));
        // 防止请求方篡改记录归属
        entity.setUserId(null);
        entity.setUpdateUser(userId);
        entity.setUpdateTime(LocalDateTime.now());

        // 起止时间和时长作为一个整体保存；未提交的端点取锁定后的当前值。
        if (entity.getStartMinute() == null) {
            entity.setStartMinute(existing.getStartMinute());
        }
        if (entity.getEndMinute() == null) {
            entity.setEndMinute(existing.getEndMinute());
        }
        calculateDuration(entity);

        var wrapper = new LambdaUpdateWrapper<TimeRecordEntity>()
                .eq(TimeRecordEntity::getId, existing.getId())
                .eq(TimeRecordEntity::getUserId, userId);
        // REST 显式 null 清空可空字段；MCP 仍沿用仅写非空字段的工具契约。
        if (restUpdate) {
            wrapper.set(
                    timeRecordReq.hasField("categoryId") && entity.getCategoryId() == null,
                    TimeRecordEntity::getCategoryId,
                    null);
            wrapper.set(timeRecordReq.hasField("title") && entity.getTitle() == null, TimeRecordEntity::getTitle, null);
            wrapper.set(
                    timeRecordReq.hasField("description") && entity.getDescription() == null,
                    TimeRecordEntity::getDescription,
                    null);
            if (timeRecordReq.hasField("relateId") && entity.getRelateId() == null) {
                wrapper.set(TimeRecordEntity::getRelateType, null).set(TimeRecordEntity::getRelateId, null);
            }
        }
        if (!this.update(entity, wrapper)) {
            throw new IllegalStateException("更新时间记录失败");
        }
        updateRelateStatusIfNecessary(entity, userId);

        LocalDate newDate = entity.getDate();
        if (replaceExercises) {
            syncExercises(
                    userId, entity.getId(), newDate == null ? existing.getDate() : newDate, exercises, lockedExercises);
        } else if (newDate != null && !newDate.equals(existing.getDate())) {
            moveExercisesToDate(userId, entity.getId(), newDate);
        }
        invalidateDayCache(userId, existing.getDate(), entity.getDate());
    }

    private void moveExercisesToDate(long userId, Long timeRecordId, LocalDate date) {
        if (!exerciseRecordService.exists(new LambdaQueryWrapper<ExerciseRecordEntity>()
                .eq(ExerciseRecordEntity::getUserId, userId)
                .eq(ExerciseRecordEntity::getTimeRecordId, timeRecordId))) {
            return;
        }
        // 时迹改期会同步写入已有运动明细，沿用运动菜单锁检查。
        secondaryLockGuard.checkMenus(userId, "/record/exercise");
        boolean updated = exerciseRecordService.update(new LambdaUpdateWrapper<ExerciseRecordEntity>()
                .eq(ExerciseRecordEntity::getUserId, userId)
                .eq(ExerciseRecordEntity::getTimeRecordId, timeRecordId)
                .set(ExerciseRecordEntity::getExerciseDate, date)
                .set(ExerciseRecordEntity::getUpdateUser, userId)
                .set(ExerciseRecordEntity::getUpdateTime, LocalDateTime.now()));
        if (!updated) {
            throw new IllegalStateException("更新运动记录日期失败");
        }
    }

    /** 关联类型和关联业务 ID 必须成对提交，单独出现任何一个都会写成无法解释的半关联。 */
    private void validateRelate(TimeRecordEntity entity, long userId) {
        Integer type = entity.getRelateType();
        Long id = entity.getRelateId();
        if ((type == null) != (id == null)) {
            throw new IllegalArgumentException("关联业务类型和关联业务ID必须同时提交");
        }
        if (type == null) {
            return;
        }
        // 有效性不依赖是否需要从未开始切换为进行中。逻辑删除由 Mapper 过滤。
        boolean exists;
        if (type.equals(RelateTypeEnum.READ.getValue())) {
            exists = readRecordService.exists(new LambdaQueryWrapper<ReadRecordEntity>()
                    .eq(ReadRecordEntity::getId, id)
                    .eq(ReadRecordEntity::getUserId, userId));
        } else if (type.equals(RelateTypeEnum.MOVIE.getValue())) {
            exists = movieService.exists(new LambdaQueryWrapper<MovieEntity>()
                    .eq(MovieEntity::getId, id)
                    .eq(MovieEntity::getUserId, userId));
        } else {
            throw new IllegalArgumentException("关联业务类型无效");
        }
        if (!exists) {
            throw new IllegalArgumentException("关联记录不存在或无权限");
        }
    }

    /** 分钟采用闭区间；时长只由有效起止时间计算，不能由请求独立写入。 */
    private void calculateDuration(TimeRecordEntity entity) {
        Integer start = entity.getStartMinute();
        Integer end = entity.getEndMinute();
        if (start == null || end == null) {
            throw new IllegalArgumentException("开始时间和结束时间不能为空");
        }
        if (start < 0 || start > 1439 || end < 0 || end > 1439) {
            throw new IllegalArgumentException("开始时间和结束时间必须在 0 到 1439 之间");
        }
        if (end < start) {
            throw new IllegalArgumentException("结束时间不能早于开始时间");
        }
        entity.setDurationMinutes(end - start + 1);
    }

    /** 全量替换时跳过无效项会误删对应旧明细，必须在写入前拒绝整次请求。 */
    private List<ExerciseRecordReq> validatedExercises(List<ExerciseRecordReq> requests) {
        if (requests == null) {
            return List.of();
        }
        for (var request : requests) {
            if (request == null || request.getExerciseTypeId() == null || request.getExerciseTypeId() <= 0) {
                throw new IllegalArgumentException("请选择有效的运动类型");
            }
        }
        return requests;
    }

    /** 按完整明细列表同步：已有 ID 原位更新，无 ID 新增，未提交的旧明细逻辑删除。 */
    private void syncExercises(
            long userId,
            Long timeRecordId,
            LocalDate date,
            List<ExerciseRecordReq> exercises,
            List<ExerciseRecordEntity> lockedExercises) {
        Map<Long, ExerciseRecordEntity> remaining =
                lockedExercises.stream().collect(Collectors.toMap(ExerciseRecordEntity::getId, exercise -> exercise));
        Set<Long> submittedIds = new HashSet<>();
        List<Long> changedTypes = new ArrayList<>();
        for (ExerciseRecordReq request : exercises) {
            if (request.getId() == null) {
                changedTypes.add(request.getExerciseTypeId());
                continue;
            }
            Long id = parseExerciseId(request.getId());
            if (!remaining.containsKey(id)) {
                throw new IllegalArgumentException("运动记录不存在或不属于当前时迹");
            }
            if (!submittedIds.add(id)) {
                throw new IllegalArgumentException("运动记录ID不能重复");
            }
            // 未改选的历史项目即使已停用，也可保留并修改数量。
            if (!Objects.equals(remaining.get(id).getExerciseTypeId(), request.getExerciseTypeId())) {
                changedTypes.add(request.getExerciseTypeId());
            }
        }
        if (!changedTypes.isEmpty()) {
            userDictDataService.requireExerciseTypes(userId, changedTypes);
        }

        List<ExerciseRecordEntity> additions = new ArrayList<>();
        for (ExerciseRecordReq request : exercises) {
            // 与 exercise_count 的非空约束及默认值一致，清空次数表示未记录有效次数。
            int count = Objects.requireNonNullElse(request.getExerciseCount(), 0);
            if (request.getId() == null) {
                ExerciseRecordEntity exercise = new ExerciseRecordEntity();
                exercise.setUserId(userId);
                exercise.setTimeRecordId(timeRecordId);
                exercise.fillCreateCommonField(userId);
                exercise.setExerciseDate(date);
                exercise.setExerciseTypeId(request.getExerciseTypeId());
                exercise.setExerciseCount(count);
                exercise.setDescription(request.getDescription());
                additions.add(exercise);
                continue;
            }

            ExerciseRecordEntity existing = remaining.remove(parseExerciseId(request.getId()));
            if (Objects.equals(existing.getExerciseDate(), date)
                    && Objects.equals(existing.getExerciseTypeId(), request.getExerciseTypeId())
                    && Objects.equals(existing.getExerciseCount(), count)
                    && Objects.equals(existing.getDescription(), request.getDescription())) {
                continue;
            }
            // 显式 set 允许清空描述，不覆盖创建审计信息。
            boolean updated = exerciseRecordService.update(new LambdaUpdateWrapper<ExerciseRecordEntity>()
                    .eq(ExerciseRecordEntity::getId, existing.getId())
                    .eq(ExerciseRecordEntity::getTimeRecordId, timeRecordId)
                    .eq(ExerciseRecordEntity::getUserId, userId)
                    .set(ExerciseRecordEntity::getExerciseDate, date)
                    .set(ExerciseRecordEntity::getExerciseTypeId, request.getExerciseTypeId())
                    .set(ExerciseRecordEntity::getExerciseCount, count)
                    .set(ExerciseRecordEntity::getDescription, request.getDescription())
                    .set(ExerciseRecordEntity::getUpdateUser, userId)
                    .set(ExerciseRecordEntity::getUpdateTime, LocalDateTime.now()));
            if (!updated) {
                throw new IllegalStateException("更新运动记录失败");
            }
        }
        if (!remaining.isEmpty()
                && !exerciseRecordService.remove(new LambdaQueryWrapper<ExerciseRecordEntity>()
                        .eq(ExerciseRecordEntity::getTimeRecordId, timeRecordId)
                        .eq(ExerciseRecordEntity::getUserId, userId)
                        .in(ExerciseRecordEntity::getId, remaining.keySet()))) {
            throw new IllegalStateException("删除运动记录失败");
        }
        if (!additions.isEmpty() && !exerciseRecordService.saveBatch(additions)) {
            throw new IllegalStateException("新增运动记录失败");
        }
    }

    private Long parseExerciseId(String id) {
        try {
            return Long.valueOf(id);
        } catch (NumberFormatException exception) {
            throw new IllegalArgumentException("运动记录ID格式不正确");
        }
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeById(Long id, long userId) {
        TimeRecordEntity existing = timeRecordMapper.lockOwned(id, userId);
        if (existing == null) {
            return;
        }
        LambdaQueryWrapper<TimeRecordEntity> queryWrapper = new LambdaQueryWrapper<>();
        queryWrapper.eq(TimeRecordEntity::getId, id);
        queryWrapper.eq(TimeRecordEntity::getUserId, userId);
        this.remove(queryWrapper);

        // 删除关联的运动记录
        exerciseRecordService.remove(new LambdaQueryWrapper<ExerciseRecordEntity>()
                .eq(ExerciseRecordEntity::getTimeRecordId, id)
                .eq(ExerciseRecordEntity::getUserId, userId));
        invalidateDayCache(userId, existing.getDate());
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void removeByDate(LocalDate date, long userId) {
        // 和编辑共用主记录 → 运动明细的加锁顺序，仅处理本次锁定的记录。
        List<Long> ids = timeRecordMapper.lockDayIds(userId, date);
        if (ids.isEmpty()) {
            return;
        }
        exerciseRecordService.remove(new LambdaQueryWrapper<ExerciseRecordEntity>()
                .in(ExerciseRecordEntity::getTimeRecordId, ids)
                .eq(ExerciseRecordEntity::getUserId, userId));
        int removed = timeRecordMapper.delete(new LambdaQueryWrapper<TimeRecordEntity>()
                .eq(TimeRecordEntity::getUserId, userId)
                .eq(TimeRecordEntity::getDate, date)
                .in(TimeRecordEntity::getId, ids));
        if (removed != ids.size()) {
            throw new IllegalStateException("删除时迹失败");
        }
        invalidateDayCache(userId, date);
    }

    @Override
    public Long recommendType(long userId, String date, int time) {
        // time 表示当天的第几分钟：0 为 00:00，1439 为 23:59。
        if (time < 0 || time > 1439) {
            throw new IllegalArgumentException("时间必须在 0 到 1439 之间");
        }
        LocalDate localDate = LocalDate.parse(date);
        // 日历服务已处理缺失和不连续的日期，命中参考日缓存时不再额外查工作日。
        LocalDate targetDate = workCalendarService.findPreviousComparableDate(localDate);

        // 尝试参考日同一时刻的记录；没有唯一有效记录则返回 null。
        return recommendFromReferenceDay(userId, localDate, time, targetDate, LocalDateTime.now());
    }

    /**
     * 使用最近一个同类日的记录兜底，只接受覆盖目标分钟且分类仍对用户可见的唯一记录。
     *
     * <p>参考日必须早于目标日期，且不能晚于当前日期；若参考日就是今天，
     * 仅使用结束时间严格早于当前分钟的记录。无匹配记录或存在多条候选记录时均返回 null。</p>
     *
     * @param userId 用户 ID
     * @param date 本次需要推荐分类的目标日期
     * @param minute 目标时刻距当天 00:00 的分钟数
     * @param reference 最近一个同类日的日期，可为 null
     * @param now 当前时间，用于排除尚未结束的参考记录
     * @return 唯一有效参考记录的分类 ID；无法确定时返回 null
     */
    Long recommendFromReferenceDay(long userId, LocalDate date, int minute, LocalDate reference, LocalDateTime now) {
        if (reference == null || !reference.isBefore(date) || reference.isAfter(now.toLocalDate())) {
            return noReferenceRecommendation(userId, date, minute, "NO_PAST_REFERENCE_DAY");
        }
        int endBefore = reference.equals(now.toLocalDate()) ? now.getHour() * 60 + now.getMinute() : 1440;
        if (minute >= endBefore) {
            return noReferenceRecommendation(userId, date, minute, "REFERENCE_TIME_NOT_PAST");
        }
        var categories = timeTrackerCategoryService.listUserVisibleCategories(userId);
        var visibleIds = categories.stream()
                .filter(c -> c.getId() != null && c.getName() != null)
                .map(TimeTrackerCategoryEntity::getId)
                .collect(Collectors.toSet());
        if (visibleIds.isEmpty()) {
            return noReferenceRecommendation(userId, date, minute, "NO_VISIBLE_CATEGORIES");
        }

        var candidates = queryDay(userId, reference).stream()
                .filter(row -> row.getStartMinute() >= 0
                        && row.getStartMinute() <= minute
                        && row.getEndMinute() >= minute
                        && row.getEndMinute() < endBefore)
                .filter(row -> visibleIds.contains(row.getCategoryId()))
                .limit(2)
                .toList();
        if (candidates.size() != 1) {
            return noReferenceRecommendation(
                    userId,
                    date,
                    minute,
                    candidates.isEmpty() ? "NO_VALID_REFERENCE_RECORD" : "OVERLAPPING_REFERENCE_RECORDS");
        }
        return logRecommendation(
                userId,
                date.toString(),
                minute,
                "REFERENCE_DAY",
                candidates.getFirst().getCategoryId());
    }

    private Long noReferenceRecommendation(long userId, LocalDate date, int minute, String reason) {
        log.info(
                "Time category recommendation completed: userId={}, date={}, minute={}, "
                        + "source=NONE, reason={}, categoryId=null",
                userId,
                date,
                minute,
                reason);
        return null;
    }

    private Long logRecommendation(long userId, String date, int minute, String source, Long categoryId) {
        log.info(
                "Time category recommendation completed: userId={}, date={}, minute={}, source={}, categoryId={}",
                userId,
                date,
                minute,
                source,
                categoryId);
        return categoryId;
    }

    @Override
    public RecommendNextVO recommendNext(long userId, String date) {
        LocalDate targetDate = LocalDate.parse(date);
        List<TimeRecordListVO> day = queryDay(userId, targetDate);
        // 推荐会按开始时间排序，只复制占用时段和分类，保留日列表原有顺序和推荐响应字段。
        List<TimeRecordEntity> records = new ArrayList<>(day.size());
        for (TimeRecordListVO row : day) {
            TimeRecordEntity record = new TimeRecordEntity();
            record.setStartMinute(row.getStartMinute());
            record.setEndMinute(row.getEndMinute());
            record.setCategoryId(row.getCategoryId());
            records.add(record);
        }

        TimeRecordEntity recommend = calculateRecommendNext(records, targetDate);
        return RecommendNextVO.builder().recommend(recommend).records(records).build();
    }

    @Override
    public RecommendNextVO recommendNextWithCategory(long userId, String date) {
        RecommendNextVO result = recommendNext(userId, date);

        TimeRecordEntity recommend = result.getRecommend();
        if (recommend == null) {
            log.info("Time next recommendation skipped: userId={}, date={}, reason=NO_REMAINING_TIME", userId, date);
            return result;
        }

        Long categoryId = recommendType(userId, date, recommend.getStartMinute());
        recommend.setCategoryId(categoryId);
        return result;
    }

    @Override
    public List<Map<String, Object>> listRelateTypes() {
        return RelateTypeEnum.toList();
    }

    /**
     * 计算推荐的下一个时间块
     * @return 推荐时间块；当天没有剩余分钟时返回 null
     */
    public TimeRecordEntity calculateRecommendNext(List<TimeRecordEntity> records, LocalDate targetDate) {
        records.sort(Comparator.comparingInt(TimeRecordEntity::getStartMinute));

        boolean isToday = LocalDate.now().equals(targetDate);
        int lastEndTime = -1;
        int startTime = 0;
        int endTime = 0;
        boolean foundGap = false;

        for (TimeRecordEntity record : records) {
            if (record.getStartMinute() > lastEndTime + 1) {
                startTime = lastEndTime + 1;
                endTime = record.getStartMinute() - 1;
                foundGap = true;
                break;
            }
            lastEndTime = Math.max(lastEndTime, record.getEndMinute());
        }

        if (!foundGap) {
            startTime = lastEndTime + 1;
            if (startTime > 1439) {
                return null;
            }
            if (isToday) {
                LocalDateTime now = LocalDateTime.now();
                endTime = now.getHour() * 60 + now.getMinute();
            } else {
                endTime = startTime + 29;
            }
        }

        if (endTime < startTime) {
            endTime = startTime;
        }

        // 限制最大值为 1439 (23:59)
        if (endTime > 1439) {
            endTime = 1439;
        }

        TimeRecordEntity result = new TimeRecordEntity();
        result.setStartMinute(startTime);
        result.setEndMinute(endTime);
        result.setDate(targetDate);
        result.setDurationMinutes(endTime - startTime + 1);

        return result;
    }
}
