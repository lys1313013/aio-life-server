package top.aiolife.statistics.mapper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import top.aiolife.statistics.pojo.vo.StatisticFieldVO;
import top.aiolife.statistics.pojo.vo.StatisticOptionVO;
import top.aiolife.statistics.pojo.vo.StatisticSourceVO;

/**
 * 受控的来源和关联。仅此处定义物理表达式，管理员只能组合已登记的字段。
 * 一个主表主键始终只占一行。关联时迹的时长不可求和，避免同段运动重复计时。
 */
public final class StatisticCatalog {
    private StatisticCatalog() {}

    private static final List<String> NUMERIC = List.of("sum", "avg", "min", "max", "count", "distinct");
    private static final List<String> DIMENSION = List.of("distinct", "count");
    private static final List<StatisticOptionVO> STATUS = List.of(
            option("not_started", "待开始"), option("in_progress", "进行中"),
            option("completed", "已完成"), option("on_hold", "搁置"));
    private static final List<StatisticOptionVO> MEDIA_TYPES =
            List.of(option("1", "电影"), option("2", "剧集"), option("3", "动漫"), option("4", "纪录片"), option("5", "其他"));

    public record Column(String expression, StatisticFieldVO field, String parentExpression) {}

    public record Join(String name, String menu, String sql) {}

    public record DateColumn(String name, String expression) {}

    public static final class Source {
        private final String table;
        private final String name;
        private final String menu;
        private final Map<String, DateColumn> dates = new LinkedHashMap<>();
        private final Map<String, Join> joins = new LinkedHashMap<>();
        private final Map<String, Column> columns = new LinkedHashMap<>();

        private Source(String table, String name, String menu) {
            this.table = table;
            this.name = name;
            this.menu = menu;
            column("records", "记录数", "条", "id", "r.id", "", "", false, List.of("count"), List.of());
            column("days", "记录天数", "天", "date", "", "", "", false, List.of("distinct"), List.of());
        }

        public String table() {
            return table;
        }

        public String menu() {
            return menu;
        }

        public Join join(String code) {
            return require(joins, code, "关联");
        }

        public Column column(String code) {
            return require(columns, code, "字段");
        }

        public DateColumn date(String code) {
            return require(dates, code, "日期字段");
        }

        private Source date(String code, String label, String expression) {
            dates.put(code, new DateColumn(label, expression));
            return this;
        }

        private Source join(String code, String label, String permission, String sql) {
            joins.put(code, new Join(label, permission, sql));
            return this;
        }

        private Source column(
                String code,
                String label,
                String unit,
                String kind,
                String sql,
                String relation,
                String dictionary,
                boolean filterable,
                List<String> functions,
                List<StatisticOptionVO> options) {
            columns.put(
                    code,
                    new Column(
                            sql,
                            new StatisticFieldVO(
                                    code, label, unit, kind, relation, dictionary, filterable, functions, options),
                            null));
            return this;
        }

        private Source number(String code, String label, String unit, String sql) {
            return column(code, label, unit, "number", sql, "", "", true, NUMERIC, List.of());
        }

        private Source choice(String code, String label, String sql, List<StatisticOptionVO> choices) {
            return column(code, label, "", "enum", sql, "", "", true, DIMENSION, choices);
        }

        private Source dictionary(String code, String label, String type, String foreignKey) {
            String alias = "d" + joins.size();
            join(
                    code,
                    label + " · 用户字典",
                    menu,
                    " LEFT JOIN user_dict_data " + alias + " ON "
                            + alias + ".id = r." + foreignKey + " AND " + alias + ".is_deleted = 0 AND "
                            + alias + ".template_id IS NULL AND " + alias + ".dict_type = '" + type + "' AND ("
                            + alias + ".user_id IS NULL OR " + alias + ".user_id = r.user_id)");
            var field = new StatisticFieldVO(code, label, "", "dictionary", code, type, true, DIMENSION, List.of());
            columns.put(
                    code, new Column(alias + ".id", field, type.equals("exercise_type") ? alias + ".parent_id" : null));
            return this;
        }

        public StatisticSourceVO describe() {
            List<StatisticOptionVO> range = new ArrayList<>();
            List<StatisticOptionVO> links = new ArrayList<>();
            dates.forEach((code, d) -> range.add(option(code, d.name())));
            joins.forEach((code, j) -> links.add(option(code, j.name())));
            return new StatisticSourceVO(
                    table,
                    name,
                    range,
                    links,
                    columns.values().stream().map(Column::field).toList());
        }
    }

    private static StatisticOptionVO option(String code, String name) {
        return new StatisticOptionVO(code, name);
    }

    private static <T> T require(Map<String, T> map, String code, String kind) {
        T item = map.get(code);
        if (item == null) {
            throw new IllegalArgumentException("未知的统计" + kind);
        }
        return item;
    }

    private static final List<Source> SOURCES = List.of(
            new Source("time_record", "时迹", "/time/time-tracker")
                    .date("date", "记录日期", "r.date")
                    .number("duration", "时长", "分钟", "r.duration_minutes")
                    .number("startMinute", "开始分钟", "分钟", "r.start_minute")
                    .number("endMinute", "结束分钟", "分钟", "r.end_minute")
                    .join(
                            "category",
                            "时迹分类",
                            "/time/time-tracker",
                            " LEFT JOIN time_tracker_category c ON c.id = r.category_id AND c.is_deleted = 0"
                                    + " AND (c.user_id IS NULL OR c.user_id = r.user_id)")
                    .column(
                            "category",
                            "分类",
                            "",
                            "dictionary",
                            "c.id",
                            "category",
                            "time_category",
                            true,
                            DIMENSION,
                            List.of())
                    .join(
                            "reading",
                            "关联阅读",
                            "/record/read",
                            " LEFT JOIN read_record b ON r.relate_type = 1 AND b.id = r.relate_id AND b.user_id = r.user_id AND b.is_deleted = 0")
                    .column(
                            "bookType",
                            "阅读类型",
                            "",
                            "enum",
                            "b.type::text",
                            "reading",
                            "",
                            true,
                            DIMENSION,
                            List.of(option("1", "书籍"), option("2", "文章")))
                    .join(
                            "movie",
                            "关联影视",
                            "/record/movie",
                            " LEFT JOIN movie m ON r.relate_type = 2 AND m.id = r.relate_id AND m.user_id = r.user_id AND m.is_deleted = 0")
                    .column("movieType", "影视类型", "", "enum", "m.type::text", "movie", "", true, DIMENSION, MEDIA_TYPES),
            new Source("exercise_record", "运动", "/record/exercise")
                    .date("exerciseDate", "运动日期", "r.exercise_date")
                    .number("quantity", "运动数量", "个", "r.exercise_count")
                    .dictionary("exerciseType", "运动类型", "exercise_type", "exercise_type_id")
                    .join(
                            "time",
                            "关联时迹",
                            "/time/time-tracker",
                            " LEFT JOIN time_record t ON t.id = r.time_record_id AND t.user_id = r.user_id AND t.is_deleted = 0")
                    .column(
                            "duration",
                            "关联时迹时长",
                            "分钟",
                            "number",
                            "t.duration_minutes",
                            "time",
                            "",
                            true,
                            List.of("min", "max"),
                            List.of())
                    .column("sessions", "关联时迹数", "段", "id", "t.id", "time", "", false, List.of("distinct"), List.of())
                    .column(
                            "timeCategory",
                            "时迹分类",
                            "",
                            "dictionary",
                            "t.category_id",
                            "time",
                            "time_category",
                            true,
                            DIMENSION,
                            List.of()),
            new Source("read_record", "阅读", "/record/read")
                    .date("finishDate", "读完日期", "r.finish_date")
                    .date("startDate", "开始阅读日", "r.start_date")
                    .choice("type", "阅读类型", "r.type::text", List.of(option("1", "书籍"), option("2", "文章")))
                    .choice("status", "阅读状态", "r.status", STATUS)
                    .number("rating", "评分", "星", "r.rating"),
            new Source("movie", "影视", "/record/movie")
                    .date("finishDate", "看完日期", "r.finish_date")
                    .date("startDate", "开始观看日", "r.start_date")
                    .choice("type", "影视类型", "r.type::text", MEDIA_TYPES)
                    .choice("status", "观看状态", "r.status", STATUS)
                    .number("rating", "评分", "星", "r.rating"),
            new Source("income", "收入", "/finance/income")
                    .date("incomeDate", "收入日期", "r.income_date")
                    .number("amount", "税前金额", "元", "r.gross_amount")
                    .number("tax", "税额", "元", "r.tax_amount")
                    .number("net", "税后金额", "元", "(r.gross_amount - COALESCE(r.tax_amount, 0))")
                    .dictionary("incomeType", "收入类型", "income_type", "income_type_id"),
            new Source("expense", "支出", "/finance/expense")
                    .date("expenseDate", "支出日期", "r.expense_date")
                    .number("amount", "记账金额", "元", "r.bookkeeping_amount")
                    .number("refund", "退款金额", "元", "r.refund_amount")
                    .dictionary("expenseType", "支出类型", "exp_type", "expense_type_id")
                    .dictionary("payment", "支付方式", "pay_type", "pay_type_id"),
            new Source("event_record", "活动", "/record/event-records")
                    .date("eventDate", "活动日期", "r.event_date")
                    .number("minutes", "活动时长", "分钟", "r.duration_minutes")
                    .number("price", "票价", "元", "r.ticket_price")
                    .number("rating", "评分", "星", "r.rating")
                    .column("city", "城市", "", "text", "r.city", "", "", true, DIMENSION, List.of())
                    .column("eventType", "活动类型", "", "text", "r.event_type", "", "", true, DIMENSION, List.of()));

    public static Source source(String code) {
        return SOURCES.stream()
                .filter(s -> s.table.equals(code))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("不支持的统计主表"));
    }

    public static List<StatisticSourceVO> describe() {
        return SOURCES.stream().map(Source::describe).toList();
    }
}
