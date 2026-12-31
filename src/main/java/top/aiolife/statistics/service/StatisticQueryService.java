package top.aiolife.statistics.service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.statistics.mapper.StatisticAggregateMapper;
import top.aiolife.statistics.mapper.StatisticSql;
import top.aiolife.statistics.pojo.req.StatisticDefinitionReq;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.statistics.pojo.req.StatisticQueryReq;
import top.aiolife.statistics.pojo.vo.StatisticDayVO;
import top.aiolife.statistics.pojo.vo.StatisticOptionVO;
import top.aiolife.statistics.pojo.vo.StatisticResultVO;
import top.aiolife.statistics.pojo.vo.StatisticViewVO;

/** 通用日期统计。权限始终取当前请求，客户端不能指定用户。 */
@Service
@RequiredArgsConstructor
public class StatisticQueryService {
    private final StatisticViewService views;
    private final StatisticAggregateMapper aggregates;
    private final HomeSectionAccessGuard access;
    private final ITimeTrackerCategoryService categories;
    private final UserDictDataService dictionaries;

    public List<StatisticViewVO> list(long user) {
        var allowed = access.accessibleMenus(user);
        return views.published().stream()
                .filter(d -> allowed.containsAll(d.menus()))
                .map(StatisticDefinition::view)
                .toList();
    }

    private StatisticDefinition check(long user, StatisticDefinition definition) {
        access.check(user, definition.menus().toArray(String[]::new));
        return definition;
    }

    public StatisticViewVO describe(long user, String code) {
        return check(user, views.published(code)).view();
    }

    public List<StatisticOptionVO> options(long user, String code, String field) {
        var def = check(user, views.published(code));
        var column = def.field(field);
        if (!column.filterable() || !column.kind().equals("dictionary")) {
            throw new IllegalArgumentException("该字段未开放分类选择");
        }
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, Long> parents = new LinkedHashMap<>();
        if (column.dictionary().equals("time_category")) {
            access.check(user, "/profile/category-management");
            for (var row : categories.listUserCategories(user)) {
                names.put(row.getId(), row.getName());
                parents.put(row.getId(), row.getParentId());
            }
        } else {
            for (var row : dictionaries.listUserVisibleDictData(user, column.dictionary(), true)) {
                names.put(row.getId(), row.getDictLabel());
                parents.put(row.getId(), row.getParentId());
            }
        }
        return names.entrySet().stream()
                .map(e -> {
                    var parent = names.get(parents.get(e.getKey()));
                    return new StatisticOptionVO(
                            e.getKey().toString(),
                            parent == null ? e.getValue() : parent + " / " + e.getValue(),
                            parent == null ? null : parents.get(e.getKey()).toString());
                })
                .toList();
    }

    /** SQL 的 AND 条件与顺序和重复次数无关。只规范化实际的数值列，保留文本与字典的原义。 */
    public record MeasureKey(String view, String field, String function, Set<StatisticSql.Filter> filters) {}

    private static MeasureKey measureKey(StatisticMeasureReq measure, List<StatisticSql.Filter> filters) {
        var normalized = filters.stream()
                .map(filter -> filter.value() instanceof BigDecimal number
                        ? new StatisticSql.Filter(filter.field(), filter.operator(), number.stripTrailingZeros())
                        : filter)
                .collect(Collectors.toUnmodifiableSet());
        return new MeasureKey(measure.view(), measure.field(), measure.function(), normalized);
    }

    private static void checkDistinct(MeasureKey key, Set<MeasureKey> seen) {
        if (seen != null && !seen.add(key)) {
            throw new IllegalArgumentException("请勿重复添加同一指标");
        }
    }

    public void validate(long user, StatisticMeasureReq measure) {
        validate(user, measure, null);
    }

    public void validate(long user, StatisticMeasureReq measure, Set<MeasureKey> seen) {
        var filters = bind(user, check(user, views.published(measure.view())), measure, null);
        if (seen != null) {
            checkDistinct(measureKey(measure, filters), seen);
        }
    }

    /** 运动数量没有跨项目的统一单位。允许选择停用的历史项目，但分组和排除条件不能限定计量口径。 */
    private List<StatisticSql.Filter> bind(
            long user, StatisticDefinition definition, StatisticMeasureReq measure, GoalBatch batch) {
        var filters = definition.bind(measure);
        if (definition.requiresExerciseItem(measure.field(), measure.function())) {
            var selected = filters.stream()
                    .filter(f -> "exerciseType".equals(f.field()) && "eq".equals(f.operator()))
                    .map(StatisticSql.Filter::value)
                    .distinct()
                    .toList();
            if (selected.size() != 1 || !exerciseItems(user, batch).contains(selected.getFirst())) {
                throw new IllegalArgumentException("运动数量求和或平均时，请用“等于”选择一个具体运动项目");
            }
        }
        return filters;
    }

    private Set<Long> exerciseItems(long user, GoalBatch batch) {
        if (batch != null && batch.exerciseItems != null) {
            return batch.exerciseItems;
        }
        var ids = dictionaries.listUserVisibleDictData(user, "exercise_type", true).stream()
                .filter(item -> item.getParentId() != null)
                .map(item -> item.getId())
                .collect(Collectors.toSet());
        if (batch != null) {
            batch.exerciseItems = ids;
        }
        return ids;
    }

    private record QueryKey(
            MeasureKey measure,
            LocalDate start,
            LocalDate end,
            List<LocalDate> eligible,
            boolean groupDays,
            BigDecimal dailyMinimum) {}

    /** 仅供本次同一用户的目标列表使用。每个视图编码在一批内固定对应一个发布版。 */
    public static final class GoalBatch {
        private final long user;
        private final StatisticViewService.PublishedViews views;
        private final Set<String> allowed;
        private final Map<QueryKey, StatisticResultVO> results = new HashMap<>();
        private Set<Long> exerciseItems;

        private GoalBatch(long user, StatisticViewService.PublishedViews views, Set<String> allowed) {
            this.user = user;
            this.views = views;
            this.allowed = allowed;
        }

        private StatisticDefinition require(long owner, String code) {
            if (owner != user) {
                throw new IllegalArgumentException("目标不属于当前用户");
            }
            var definition = views.require(code);
            if (!allowed.containsAll(definition.menus())) {
                throw new ResponseStatusException(HttpStatus.FORBIDDEN, "请检查来源权限或解锁后重试");
            }
            return definition;
        }
    }

    public GoalBatch goalBatch(long user, Set<String> codes) {
        var published = views.publishedByCode(codes);
        var paths = published.definitions().values().stream()
                .flatMap(definition -> definition.menus().stream())
                .collect(Collectors.toSet());
        return new GoalBatch(user, published, access.allowedSources(user, paths));
    }

    public StatisticResultVO preview(long user, StatisticDefinitionReq definition, StatisticQueryReq input) {
        return execute(user, check(user, StatisticDefinition.resolve(definition)), input, null, null, null);
    }

    public StatisticResultVO query(long user, StatisticQueryReq input) {
        return query(user, input, null);
    }

    public StatisticResultVO query(long user, StatisticQueryReq input, GoalBatch batch) {
        return execute(user, resolve(user, input.measure(), batch), input, null, null, batch);
    }

    private StatisticDefinition resolve(long user, StatisticMeasureReq measure, GoalBatch batch) {
        return batch == null ? check(user, views.published(measure.view())) : batch.require(user, measure.view());
    }

    /** 仅服务端提供周期有效日期。同一目标的重复指标检查先于跨目标的结果复用。 */
    public StatisticResultVO period(
            long user,
            StatisticMeasureReq measure,
            LocalDate start,
            LocalDate end,
            List<LocalDate> eligible,
            Set<MeasureKey> seen,
            GoalBatch batch) {
        var input = new StatisticQueryReq(measure, start, end, "day", null);
        var definition = resolve(user, measure, batch);
        var days = eligible.size() == ChronoUnit.DAYS.between(start, end) + 1 ? null : List.copyOf(eligible);
        return execute(user, definition, input, days, seen, batch);
    }

    private StatisticResultVO execute(
            long user,
            StatisticDefinition definition,
            StatisticQueryReq input,
            List<LocalDate> eligible,
            Set<MeasureKey> seen,
            GoalBatch batch) {
        long range = ChronoUnit.DAYS.between(input.start(), input.end());
        if (range < 0 || range >= 3660) {
            throw new IllegalArgumentException("日期范围需在 1 至 3660 天内");
        }
        var measure = input.measure();
        boolean group = "day".equals(input.groupBy());
        if (!group && input.dailyMinimum() != null) {
            throw new IllegalArgumentException("请先选择按天统计");
        }
        var data = definition.data();
        var filters = bind(user, definition, measure, batch);
        var key = batch != null || seen != null ? measureKey(measure, filters) : null;
        checkDistinct(key, seen);
        var plan = new StatisticSql.Plan(
                user,
                data.source(),
                data.relations(),
                data.dateField(),
                measure.field(),
                measure.function(),
                filters,
                input.start(),
                input.end(),
                eligible,
                group);
        if (batch == null) {
            return aggregate(definition, input, plan);
        }
        var queryKey = new QueryKey(key, input.start(), input.end(), eligible, group, input.dailyMinimum());
        return batch.results.computeIfAbsent(queryKey, ignored -> aggregate(definition, input, plan));
    }

    private StatisticResultVO aggregate(
            StatisticDefinition definition, StatisticQueryReq input, StatisticSql.Plan plan) {
        var data = definition.data();
        var measure = input.measure();
        var rows = aggregates.aggregate(plan);
        BigDecimal value = null;
        var days = new ArrayList<StatisticDayVO>();
        for (var row : rows) {
            // 日达标、整期与一次性目标都使用原始聚合精度。仅补齐小数位，不对平均值提前舍入。
            var amount = row.amount().stripTrailingZeros();
            if (amount.scale() < 2) {
                amount = amount.setScale(2);
            }
            if (row.day() == null) {
                value = amount;
            } else {
                days.add(new StatisticDayVO(row.day().toString(), amount));
            }
        }
        if (value == null) {
            throw new IllegalStateException("统计查询缺少合计");
        }
        if (input.dailyMinimum() != null) {
            value = BigDecimal.valueOf(days.stream()
                    .filter(day -> day.value().compareTo(input.dailyMinimum()) >= 0)
                    .count());
        }
        var field = definition.field(measure.field());
        String unit = switch (measure.function()) {
            case "count" -> field.code().equals("records") ? field.unit() : "条";
            case "distinct" -> field.unit().isBlank() ? "种" : field.unit();
            default -> field.unit();
        };
        return new StatisticResultVO(
                value, days, data.name() + " · " + field.name(), input.dailyMinimum() == null ? unit : "天");
    }
}
