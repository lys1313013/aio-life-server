package top.aiolife.core.mybatis;

/** 由各 Mapper 指定固定表名。按 ID 顺序加锁后再按展示顺序读取，避免并发拖动使用旧顺序。 */
public final class ItemOrderSql {
    private ItemOrderSql() {}

    public static final String LOCK = """
             WHERE user_id = #{userId} AND is_deleted = 0 ORDER BY id FOR UPDATE
            ) locked
            """;

    private static final String CHANGES = """
            FROM (VALUES
              <foreach collection="changes" item="change" separator=",">
                (#{change.id}, #{change.sortOrder}, #{change.isPinned})
              </foreach>
            ) AS changed(id, rank, pinned)
            WHERE item.user_id = #{userId} AND item.is_deleted = 0 AND item.id = changed.id
            </script>
            """;

    private static final String ORDER_FIELDS =
            "sort_order = changed.rank, update_user = #{userId}, update_time = CURRENT_TIMESTAMP " + CHANGES;
    public static final String UPDATE = " AS item SET " + ORDER_FIELDS;
    public static final String UPDATE_WITH_PIN = " AS item SET is_pinned = changed.pinned, " + ORDER_FIELDS;
    /** 用于内容更新时间参与业务排序的列表，调整位置不代表编辑内容。 */
    public static final String UPDATE_POSITION_ONLY = " AS item SET sort_order = changed.rank " + CHANGES;
}
