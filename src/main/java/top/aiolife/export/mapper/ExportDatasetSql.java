package top.aiolife.export.mapper;

import static top.aiolife.export.mapper.SqlDatasetDefinition.identifier;

import top.aiolife.record.enums.DictTypeEnum;

import java.util.Map;
import java.util.StringJoiner;

/** 所有动态标识符来自已校验的发布白名单，所有运行时值使用绑定参数。 */
public final class ExportDatasetSql {
    private ExportDatasetSql() {}

    public static String select(Map<String, Object> parameters) {
        var definition = (SqlDatasetDefinition) parameters.get("definition");
        var projection = new StringJoiner(", ");
        for (var column : definition.columns()) {
            // 日期和时刻分别按本地值导出，避免 JDBC 日期经 JSON 序列化后跨日。
            projection.add(switch (definition.table() + "." + column.key()) {
                case "expense.expense_date" -> "TO_CHAR(d.expense_date, 'YYYY-MM-DD') AS expense_date";
                case "expense.expense_time" -> "CAST(d.expense_time AS TEXT) AS expense_time";
                default -> "d." + identifier(column.key());
            });
        }
        for (var column : definition.relatedColumns())
            projection.add(relatedValue(definition.table(), column.key()) + " AS " + identifier(column.key()));
        StringBuilder sql =
                new StringBuilder("SELECT ")
                        .append(projection)
                        .append(" FROM ")
                        .append(identifier(definition.table()))
                        .append(" d WHERE d.is_deleted = 0");
        if (definition.ownerColumn() != null)
            sql.append(" AND d.")
                    .append(identifier(definition.ownerColumn()))
                    .append(" = #{ownerId}");
        for (var parent : definition.parents()) {
            sql.append(" AND EXISTS (SELECT 1 FROM ")
                    .append(identifier(parent.table()))
                    .append(" p WHERE p.")
                    .append(identifier(parent.targetColumn()))
                    .append(" = d.")
                    .append(identifier(parent.localColumn()))
                    .append(" AND p.")
                    .append(identifier(parent.ownerColumn()))
                    .append(" = #{ownerId} AND p.is_deleted = 0)");
        }
        if (parameters.get("cursor") != null) sql.append(" AND d.id > #{cursor}");
        return sql.append(" ORDER BY d.id ASC LIMIT #{limit}").toString();
    }

    /** 标量子查询保留无关联的主记录，聚合后每个主键仍只占一行。 */
    private static String relatedValue(String table, String column) {
        return switch (table + "." + column) {
            case "income.income_type_name" -> dictionaryLabel("income_type_id", DictTypeEnum.INCOME_TYPE);
            case "expense.expense_type_name" -> dictionaryLabel("expense_type_id", DictTypeEnum.EXP_TYPE);
            case "expense.pay_type_name" -> dictionaryLabel("pay_type_id", DictTypeEnum.PAY_TYPE);
            case "exercise_record.exercise_type_name" ->
                    dictionaryLabel("exercise_type_id", DictTypeEnum.EXERCISE_TYPE);
            case "household_item.category_name" -> dictionaryLabel("type_id", DictTypeEnum.HOUSEHOLD_TYPE);
            case "device.device_type_name" -> dictionaryLabel("type", DictTypeEnum.DEVICE_TYPE);
            case "time_record.category_name" -> categoryName("time_tracker_category");
            case "wardrobe_item.category_name" -> categoryName("wardrobe_category");
            case "wardrobe_outfit.items" -> """
                    (SELECT jsonb_agg(jsonb_build_object(
                        'itemId',w.id::text, 'name',w.name, 'flatLayout',i.flat_layout, 'wearLayout',i.wear_layout)
                         ORDER BY i.sort_order,i.id)::text
                     FROM wardrobe_outfit_item i JOIN wardrobe_item w ON w.id=i.item_id
                     WHERE i.outfit_id=d.id AND i.user_id=#{ownerId} AND i.is_deleted=0
                       AND w.user_id=#{ownerId} AND w.is_deleted=0)
                    """;
            case "honor_record.category_name" ->
                    "COALESCE(" + categoryName("honor_category") + ", d.custom_category)";
            case "expense.tag_names" -> """
                    (SELECT string_agg(t.name, '、' ORDER BY r.pos)
                     FROM jsonb_array_elements_text(d.tag_ids) WITH ORDINALITY AS r(tag_id, pos)
                     JOIN user_tag t ON t.id::text = r.tag_id
                     WHERE t.user_id = #{ownerId} AND t.is_deleted = 0
                       AND (t.scope = 'GLOBAL' OR jsonb_exists(t.biz_types, 'expense')))
                    """;
            case "bank_card.tag_names" -> """
                    (SELECT string_agg(t.dict_label, '、' ORDER BY t.sort_order NULLS FIRST, t.id)
                     FROM bank_card_tag_rel r JOIN user_dict_data t ON t.id = r.tag_id
                     WHERE r.bank_card_id = d.id AND r.user_id = #{ownerId} AND r.is_deleted = 0
                       AND t.user_id = #{ownerId} AND t.is_deleted = 0 AND t.dict_type = 'bank_card_tag')
                    """;
            case "device.expense_ids" -> """
                    (SELECT string_agg(e.id::text, '、' ORDER BY e.id)
                     FROM device_expense r JOIN expense e ON e.id = r.expense_id
                     WHERE r.device_id = d.id AND r.user_id = #{ownerId} AND r.is_deleted = 0
                       AND e.user_id = #{ownerId} AND e.is_deleted = 0)
                    """;
            default -> throw new IllegalArgumentException("Unknown related export column");
        };
    }

    /** 历史记录保留停用项名称。公共预设按本人覆盖值展示，只读预设始终使用原名。 */
    private static String dictionaryLabel(String column, DictTypeEnum type) {
        // 设备以字符串保存类型 ID，其他业务直接使用 bigint。
        String id = type == DictTypeEnum.DEVICE_TYPE ? "b.id::text" : "b.id";
        return """
                (SELECT COALESCE(o.dict_label, b.dict_label)
                 FROM user_dict_data b
                 LEFT JOIN user_dict_data o ON b.user_id IS NULL AND b.is_readonly = 0
                   AND o.template_id = b.id AND o.user_id = d.user_id
                   AND o.dict_type = b.dict_type AND o.is_deleted = 0
                 WHERE %s = d.%s AND b.dict_type = '%s' AND b.template_id IS NULL
                   AND b.is_deleted = 0 AND (b.user_id IS NULL OR b.user_id = d.user_id))
                """.formatted(id, identifier(column), type.getValue());
    }

    private static String categoryName(String table) {
        return "(SELECT c.name FROM " + identifier(table)
                + " c WHERE c.id = d.category_id AND c.is_deleted = 0"
                + " AND (c.user_id = #{ownerId} OR c.user_id IS NULL))";
    }
}
