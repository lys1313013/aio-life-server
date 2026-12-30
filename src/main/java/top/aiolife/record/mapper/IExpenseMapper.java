package top.aiolife.record.mapper;

import com.alibaba.fastjson2.JSON;
import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.vo.ExpStaByYearVO;
import top.aiolife.record.pojo.vo.ExpensePageVO;
import top.aiolife.record.pojo.vo.ExpenseTagSummaryVO;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/03 21:50
 */
public interface IExpenseMapper extends BaseMapper<ExpenseEntity> {

    @Select("""
            SELECT COUNT(*) AS total, CAST(COALESCE(SUM(bookkeeping_amount), 0) AS DECIMAL(38, 2)) AS total_amount
            FROM (SELECT * FROM expense WHERE is_deleted = 0) active
            ${ew.customSqlSegment}
            """)
    ExpensePageVO summarize(@Param(Constants.WRAPPER) LambdaQueryWrapper<ExpenseEntity> filter);

    @Select("SELECT * FROM expense WHERE id = #{id} AND user_id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Results(
            id = "expenseRow",
            value = {
                @Result(column = "tag_ids", property = "tagIds", typeHandler = StringListJsonTypeHandler.class),
                @Result(
                        column = "alipay_refund_ids",
                        property = "alipayRefundIds",
                        typeHandler = StringListJsonTypeHandler.class)
            })
    ExpenseEntity lockOwned(@Param("userId") long userId, @Param("id") long id);

    /** 退款可能先以负支出入库，空账本也要在查重前串行化同一用户的退款导入。 */
    @Select("SELECT 1 FROM pg_advisory_xact_lock(hashtextextended('expense_refund:' || CAST(#{uid} AS text), 0))")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int lockRefundImport(@Param("uid") long userId);

    /** 同一原交易可能有多次部分退款，读取精确批次再比对。 */
    @Select("""
            <script>
            SELECT transaction_id, refund_amount, alipay_refund_ids FROM expense
            WHERE user_id = #{uid} AND is_deleted = 0
              AND (alipay_refund_ids IS NOT NULL OR refund_amount > 0
                   OR (transaction_status = '退款成功' AND transaction_amount &lt; 0))
              AND SPLIT_PART(COALESCE(alipay_refund_ids ->> 0, transaction_id), '_', 1) IN
              <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </script>
            """)
    @ResultMap("expenseRow")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ExpenseEntity> refundsByOriginal(@Param("uid") long userId, @Param("ids") List<String> ids);

    @Select("""
            SELECT TO_CHAR(expense_date, 'YYYY') AS year ,sum(bookkeeping_amount) as bookkeeping_amount,expense_type_id AS type_id
            FROM expense
            WHERE user_id = #{userId} and is_deleted = 0
            GROUP BY TO_CHAR(expense_date, 'YYYY'), expense_type_id
            """)
    List<ExpStaByYearVO> statisticsByYear(long userId);

    @Select("""
            SELECT TO_CHAR(expense_date, 'YYYY') AS year, TO_CHAR(expense_date, 'MM') AS month ,sum(bookkeeping_amount) as bookkeeping_amount,expense_type_id AS type_id
            FROM expense
            WHERE user_id = #{userId} and is_deleted = 0
            GROUP BY TO_CHAR(expense_date, 'YYYY'), TO_CHAR(expense_date, 'MM'), expense_type_id
            """)
    List<ExpStaByYearVO> statisticsByMonth(long userId);

    @Select("""
            <script>
            SELECT * FROM expense WHERE user_id = #{uid} AND is_deleted = 0 AND id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY id FOR UPDATE
            </script>
            """)
    @ResultMap("expenseRow")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ExpenseEntity> lockBatch(@Param("uid") long uid, @Param("ids") List<Long> ids);

    @Select("""
            SELECT CASE WHEN EXISTS(SELECT 1 FROM expense WHERE user_id = #{uid} AND is_deleted = 0
              AND tag_ids @> jsonb_build_array(CAST(#{tagId} AS text))) THEN 1 ELSE 0 END
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    boolean usesTag(@Param("uid") long uid, @Param("tagId") long tagId);

    @Select("""
            <script>
            SELECT t.id AS tag_id, t.name, t.color, t.icon, COUNT(*) AS expense_count,
                   CAST(SUM(e.bookkeeping_amount) AS DECIMAL(38,2)) AS total_amount
            FROM expense e CROSS JOIN LATERAL jsonb_array_elements_text(e.tag_ids) AS r(tag_id)
            JOIN user_tag t ON t.id::text = r.tag_id AND t.user_id = e.user_id AND t.is_deleted = 0
            WHERE e.user_id = #{uid} AND e.is_deleted = 0
              AND (t.scope = 'GLOBAL' OR jsonb_exists(t.biz_types, 'expense'))
            <if test="start != null">AND e.expense_date &gt;= #{start} AND e.expense_date &lt; #{end}</if>
            GROUP BY t.id ORDER BY total_amount DESC, t.id
            </script>
            """)
    List<ExpenseTagSummaryVO> tagSummary(
            @Param("uid") long uid, @Param("start") LocalDate start, @Param("end") LocalDate end);

    /** 只对原始支出行筛选，分页和合计共用，不展开数组。 */
    static void filterTags(LambdaQueryWrapper<ExpenseEntity> filter, long userId, List<String> ids, String mode) {
        String hasVisibleTag = """
                jsonb_exists_any(tag_ids, ARRAY(
                    SELECT t.id::text FROM user_tag t WHERE t.user_id = {0} AND t.is_deleted = 0
                      AND (t.scope = 'GLOBAL' OR jsonb_exists(t.biz_types, 'expense'))
                ))
                """;
        switch (mode) {
            case "TAGGED" -> filter.apply(hasVisibleTag, userId);
            case "UNTAGGED" -> filter.apply("NOT " + hasVisibleTag, userId);
            case "ALL" -> filter.apply("tag_ids @> CAST({0} AS jsonb)", JSON.toJSONString(ids));
            case "ANY" ->
                filter.and(group -> ids.forEach(
                        id -> group.or().apply("tag_ids @> CAST({0} AS jsonb)", JSON.toJSONString(List.of(id)))));
            case "EXCLUDE" ->
                ids.forEach(id -> filter.apply("NOT (tag_ids @> CAST({0} AS jsonb))", JSON.toJSONString(List.of(id))));
            default -> throw new IllegalArgumentException("不支持的标签筛选方式");
        }
    }
}
