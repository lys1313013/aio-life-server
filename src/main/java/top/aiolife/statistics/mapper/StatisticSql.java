package top.aiolife.statistics.mapper;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

/** 物理表、列、关联均由受控目录解析。请求值只通过 MyBatis 绑定。 */
public final class StatisticSql {
    private StatisticSql() {}

    public record Filter(String field, String operator, Object value) {}

    public record Plan(
            long owner,
            String source,
            List<String> relations,
            String dateField,
            String field,
            String function,
            List<Filter> filters,
            LocalDate start,
            LocalDate end,
            List<LocalDate> eligible,
            boolean groupDays) {}

    public static String aggregate(Map<String, Object> params) {
        Plan plan = (Plan) params.get("plan");
        var source = StatisticCatalog.source(plan.source());
        String date = source.date(plan.dateField()).expression();
        var column = source.column(plan.field());
        if (!column.field().functions().contains(plan.function())) {
            throw new IllegalArgumentException("聚合方式不可用");
        }
        String value = plan.field().equals("days") ? "CAST(" + date + " AS date)" : column.expression();
        String projection = switch (plan.function()) {
            case "sum" -> "SUM(" + value + ")";
            case "min" -> "MIN(" + value + ")";
            case "max" -> "MAX(" + value + ")";
            case "avg" -> "AVG(" + value + ")";
            case "count" -> "COUNT(" + value + ")";
            case "distinct" -> "COUNT(DISTINCT " + value + ")";
            default -> throw new IllegalArgumentException("聚合方式无效");
        };
        var sql = new StringBuilder("SELECT ")
                .append(plan.groupDays() ? "CAST(" + date + " AS date)" : "NULL::date")
                .append(" AS day, COALESCE(")
                .append(projection)
                .append(", 0)::numeric AS amount FROM ")
                .append(source.table())
                .append(" r");
        for (String relation : plan.relations()) {
            sql.append(source.join(relation).sql());
        }
        sql.append(" WHERE r.user_id = #{plan.owner} AND r.is_deleted = 0 AND ")
                .append(date)
                .append(" >= #{plan.start} AND ")
                .append(date)
                .append(" < CAST(#{plan.end} AS date) + 1");
        for (int i = 0; i < plan.filters().size(); i++) {
            Filter filter = plan.filters().get(i);
            String op = switch (filter.operator()) {
                case "eq" -> "=";
                case "ne" -> "<>";
                case "gt" -> ">";
                case "gte" -> ">=";
                case "lt" -> "<";
                case "lte" -> "<=";
                default -> throw new IllegalArgumentException("筛选运算符无效");
            };
            var dimension = source.column(filter.field());
            String parameter = "#{plan.filters[" + i + "].value}";
            if (dimension.parentExpression() != null) {
                // 同一运动维度可选整组或单项。复用已限制归属的字典关联，不展开记录行。
                sql.append(" AND (")
                        .append(dimension.expression())
                        .append(' ')
                        .append(op)
                        .append(' ')
                        .append(parameter)
                        .append(op.equals("=") ? " OR " : " AND ")
                        .append("COALESCE(")
                        .append(dimension.parentExpression())
                        .append(", ")
                        .append(dimension.expression())
                        .append(") ")
                        .append(op)
                        .append(' ')
                        .append(parameter)
                        .append(')');
            } else {
                sql.append(" AND ")
                        .append(dimension.expression())
                        .append(' ')
                        .append(op)
                        .append(' ')
                        .append(parameter);
            }
        }
        if (plan.eligible() != null) {
            if (plan.eligible().isEmpty()) {
                sql.append(" AND FALSE");
            } else {
                sql.append(" AND CAST(")
                        .append(date)
                        .append(" AS date) IN (")
                        .append(IntStream.range(0, plan.eligible().size())
                                .mapToObj(i -> "#{plan.eligible[" + i + "]}")
                                .collect(Collectors.joining(",")))
                        .append(')');
            }
        }
        // 合计来自原始集合，不能把每日均值再平均或把每日去重数相加。
        if (plan.groupDays()) {
            sql.append(" GROUP BY GROUPING SETS ((CAST(")
                    .append(date)
                    .append(" AS date)), ()) ORDER BY day NULLS LAST");
        }
        return sql.toString();
    }
}
