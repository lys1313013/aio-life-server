package top.aiolife.statistics.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import top.aiolife.statistics.mapper.StatisticCatalog;
import top.aiolife.statistics.mapper.StatisticSql;
import top.aiolife.statistics.pojo.req.StatisticDefinitionReq;
import top.aiolife.statistics.pojo.req.StatisticFilterReq;
import top.aiolife.statistics.pojo.req.StatisticMeasureReq;
import top.aiolife.statistics.pojo.vo.StatisticDefinitionVO;
import top.aiolife.statistics.pojo.vo.StatisticFieldVO;
import top.aiolife.statistics.pojo.vo.StatisticFilterVO;
import top.aiolife.statistics.pojo.vo.StatisticViewVO;

/** 草稿、发布和执行共用同一份语义校验。管理员的固定条件与用户条件取交集。 */
record StatisticDefinition(
        StatisticDefinitionReq data,
        StatisticCatalog.Source source,
        List<StatisticFieldVO> fields,
        Set<String> menus,
        List<StatisticSql.Filter> fixed) {
    static StatisticDefinition resolve(StatisticDefinitionReq data) {
        var source = StatisticCatalog.source(data.source());
        source.date(data.dateField());
        Set<String> menus = new LinkedHashSet<>();
        menus.add(source.menu());
        if (data.relations().size() != new HashSet<>(data.relations()).size()) {
            throw new IllegalArgumentException("请勿重复关联");
        }
        for (String join : data.relations()) {
            menus.add(source.join(join).menu());
        }
        Set<String> selected = new HashSet<>();
        Set<String> codes = new HashSet<>();
        List<StatisticFieldVO> fields = new ArrayList<>();
        for (var item : data.fields()) {
            var field = source.column(item.code()).field();
            if (!codes.add(item.code())) {
                throw new IllegalArgumentException("字段重复");
            }
            if (!field.relation().isEmpty()) {
                selected.add(field.relation());
            }
            if (item.filterable() && !field.filterable()
                    || !field.functions().containsAll(item.functions())
                    || new HashSet<>(item.functions()).size()
                            != item.functions().size()) {
                throw new IllegalArgumentException("字段不支持该操作：" + field.name());
            }
            if (!item.filterable() && item.functions().isEmpty()) {
                throw new IllegalArgumentException("请为字段选择筛选或统计方式：" + field.name());
            }
            fields.add(new StatisticFieldVO(
                    field.code(),
                    item.name().trim(),
                    item.unit().trim(),
                    field.kind(),
                    field.relation(),
                    field.dictionary(),
                    item.filterable(),
                    item.functions(),
                    field.options()));
        }
        if (fields.stream().allMatch(f -> f.functions().isEmpty())) {
            throw new IllegalArgumentException("请至少开放一种统计方式");
        }
        List<StatisticSql.Filter> fixed = new ArrayList<>();
        for (var input : data.filters()) {
            var field = source.column(input.field()).field();
            if (!field.relation().isEmpty()) {
                selected.add(field.relation());
            }
            if (field.kind().equals("dictionary")) {
                throw new IllegalArgumentException("个人分类请由使用者在目标中选择");
            }
            fixed.add(filter(field, input));
        }
        if (!selected.equals(new HashSet<>(data.relations()))) {
            throw new IllegalArgumentException("关联必须与所选字段及固定条件一致");
        }
        return new StatisticDefinition(data, source, fields, menus, fixed);
    }

    private static StatisticSql.Filter filter(StatisticFieldVO field, StatisticFilterReq condition) {
        boolean numeric = field.kind().equals("number");
        if (!field.filterable()
                || !(numeric ? Set.of("eq", "ne", "gt", "gte", "lt", "lte") : Set.of("eq", "ne"))
                        .contains(condition.operator())) {
            throw new IllegalArgumentException("筛选条件不可用");
        }
        String text = condition.value();
        Object value = switch (field.kind()) {
            case "number" -> {
                if (!text.matches("-?[0-9]{1,12}([.][0-9]{1,2})?")) {
                    throw new IllegalArgumentException("筛选数值无效");
                }
                yield new BigDecimal(text);
            }
            case "dictionary" -> {
                if (!text.matches("[1-9][0-9]{0,18}")) {
                    throw new IllegalArgumentException("分类 ID 无效");
                }
                try {
                    yield Long.valueOf(text);
                } catch (NumberFormatException e) {
                    throw new IllegalArgumentException("分类 ID 无效");
                }
            }
            case "enum" -> {
                if (field.options().stream().noneMatch(o -> o.code().equals(text))) {
                    throw new IllegalArgumentException("筛选选项不可用");
                }
                yield text;
            }
            case "text" -> text;
            default -> throw new IllegalArgumentException("该字段无法筛选");
        };
        return new StatisticSql.Filter(field.code(), condition.operator(), value);
    }

    StatisticFieldVO field(String code) {
        return fields.stream()
                .filter(f -> f.code().equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("数据源未开放该字段，请重新选择"));
    }

    boolean requiresExerciseItem(String field, String function) {
        return "exercise_record".equals(data.source())
                && "quantity".equals(field)
                && ("sum".equals(function) || "avg".equals(function));
    }

    /** 新建或重新发布时阻止配置不可用的指标，已有视图仍能打开编辑。 */
    void validateMeasures() {
        if (fields.stream().anyMatch(f -> f.functions().stream().anyMatch(fn -> requiresExerciseItem(f.code(), fn)))
                && fields.stream().noneMatch(f -> "exerciseType".equals(f.code()) && f.filterable())) {
            throw new IllegalArgumentException("运动数量求和或平均需要开放运动类型筛选");
        }
    }

    List<StatisticSql.Filter> bind(StatisticMeasureReq measure) {
        if (!data.code().equals(measure.view())
                || !field(measure.field()).functions().contains(measure.function())) {
            throw new IllegalArgumentException("数据源未开放该统计方式，请重新选择");
        }
        var filters = new ArrayList<>(fixed);
        for (var condition : measure.filters()) {
            filters.add(filter(field(condition.field()), condition));
        }
        return filters;
    }

    StatisticViewVO view() {
        return new StatisticViewVO(
                data.code(), data.name().trim(), source.date(data.dateField()).name(), fields);
    }

    StatisticDefinitionVO draft() {
        return new StatisticDefinitionVO(
                data.code(),
                data.name(),
                data.source(),
                data.dateField(),
                data.relations(),
                fields,
                data.filters().stream()
                        .map(f -> new StatisticFilterVO(f.field(), f.operator(), f.value()))
                        .toList());
    }
}
