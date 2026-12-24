package top.aiolife.statistics.service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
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
        return views.published().stream().filter(d -> allowed.containsAll(d.menus())).map(StatisticDefinition::view).toList();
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
        if (!column.filterable() || !column.kind().equals("dictionary"))
            throw new IllegalArgumentException("该字段未开放分类选择");
        Map<Long, String> names = new LinkedHashMap<>();
        Map<Long, Long> parents = new LinkedHashMap<>();
        if (column.dictionary().equals("time_category")) {
            access.check(user, "/time/my-categories");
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
        return names.entrySet().stream().map(e -> {
            var parent = names.get(parents.get(e.getKey()));
            return new StatisticOptionVO(e.getKey().toString(), parent == null ? e.getValue() : parent + " / " + e.getValue());
        }).toList();
    }

    public void validate(long user, StatisticMeasureReq measure) {
        check(user, views.published(measure.view())).bind(measure);
    }

    public StatisticResultVO preview(long user, StatisticDefinitionReq definition, StatisticQueryReq input) {
        return query(user, StatisticDefinition.resolve(definition), input, null);
    }

    public StatisticResultVO query(long user, StatisticQueryReq input) {
        return query(user, views.published(input.measure().view()), input, null);
    }

    /** 仅用于服务端计算的工作日、指定星期及排除日期，不能由客户端传入归属范围。 */
    public StatisticResultVO period(long user, StatisticMeasureReq measure, LocalDate start, LocalDate end,
                                    List<LocalDate> eligible) {
        return query(user, views.published(measure.view()), new StatisticQueryReq(measure, start, end, "day", null),
                eligible.size() == ChronoUnit.DAYS.between(start, end) + 1 ? null : eligible);
    }

    private StatisticResultVO query(long user, StatisticDefinition definition, StatisticQueryReq input,
                                    List<LocalDate> eligible) {
        check(user, definition);
        long range = ChronoUnit.DAYS.between(input.start(), input.end());
        if (range < 0 || range >= 3660) throw new IllegalArgumentException("日期范围需在 1 至 3660 天内");
        var measure = input.measure();
        boolean group = "day".equals(input.groupBy());
        if (!group && input.dailyMinimum() != null) throw new IllegalArgumentException("请先选择按天统计");
        var data = definition.data();
        var plan = new StatisticSql.Plan(user, data.source(), data.relations(), data.dateField(), measure.field(),
                measure.function(), definition.bind(measure), input.start(), input.end(), eligible, group);
        var rows = aggregates.aggregate(plan);
        BigDecimal value = null;
        var days = new ArrayList<StatisticDayVO>();
        for (var row : rows) {
            var amount = row.amount().setScale(2, RoundingMode.HALF_UP);
            if (row.day() == null) value = amount;
            else days.add(new StatisticDayVO(row.day().toString(), amount));
        }
        if (value == null) throw new IllegalStateException("统计查询缺少合计");
        if (input.dailyMinimum() != null) value = BigDecimal.valueOf(days.stream()
                .filter(day -> day.value().compareTo(input.dailyMinimum()) >= 0).count());
        var field = definition.field(measure.field());
        String unit = switch (measure.function()) {
            case "count" -> field.code().equals("records") ? field.unit() : "条";
            case "distinct" -> field.unit().isBlank() ? "种" : field.unit();
            default -> field.unit();
        };
        return new StatisticResultVO(value, days, data.name() + " · " + field.name(),
                input.dailyMinimum() == null ? unit : "天");
    }
}
