package top.aiolife.membership.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.core.mybatis.ItemOrderSql;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.membership.pojo.dto.MembershipStatsAggregate;
import top.aiolife.membership.pojo.entity.MembershipRecordEntity;

/**
 * 会员 Mapper
 *
 * @author Lys
 * @date 2026/08/06
 */
@Mapper
public interface IMembershipMapper extends BaseMapper<MembershipRecordEntity> {

    String LIST_ORDER = """
            ORDER BY is_pinned DESC, sort_order,
                     CASE WHEN MAX(sort_order) OVER () > 0 THEN id END DESC NULLS LAST,
                     CASE WHEN expiry_date < #{today} THEN 1 ELSE 0 END, expiry_date ASC NULLS LAST, id DESC
            """;

    @Select("SELECT * FROM membership_record WHERE user_id = #{userId} AND is_deleted = 0 " + LIST_ORDER)
    List<MembershipRecordEntity> listOrdered(@Param("userId") long userId, @Param("today") LocalDate today);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT id, is_pinned, sort_order FROM (
              SELECT id, is_pinned, sort_order, expiry_date FROM membership_record
            """ + ItemOrderSql.LOCK + LIST_ORDER)
    List<ItemOrder.Row> lockOrder(@Param("userId") long userId, @Param("today") LocalDate today);

    @Update("<script>UPDATE membership_record" + ItemOrderSql.UPDATE_WITH_PIN)
    int updateOrder(@Param("userId") long userId, @Param("changes") List<ItemOrder.Change> changes);

    /** 到期状态包含尚未开始的记录；月均成本仅合计已经开始且未过期的记录。 */
    @Select("""
            SELECT COUNT(CASE WHEN expiry_date IS NULL OR expiry_date > #{remindDate} THEN 1 END) AS activeCount,
                   COUNT(CASE WHEN auto_renew = 0 AND expiry_date BETWEEN #{today} AND #{remindDate} THEN 1 END) AS expiringCount,
                   COUNT(CASE WHEN auto_renew = 1 AND expiry_date BETWEEN #{today} AND #{remindDate} THEN 1 END) AS renewingCount,
                   COUNT(CASE WHEN expiry_date < #{today} THEN 1 END) AS expiredCount,
                   COUNT(CASE WHEN auto_renew = 0 AND expiry_date BETWEEN #{today} AND #{monthEnd} THEN 1 END) AS expiringThisMonthCount,
                   COUNT(CASE WHEN auto_renew = 1 AND expiry_date BETWEEN #{today} AND #{monthEnd} THEN 1 END) AS renewingThisMonthCount,
                   COALESCE(SUM(CASE WHEN expiry_date >= #{today}
                                     AND (start_date IS NULL OR start_date <= #{today})
                                     THEN monthly_amount ELSE 0 END), 0) AS monthlyAmount
            FROM membership_record
            WHERE user_id = #{userId} AND is_deleted = 0
            """)
    MembershipStatsAggregate aggregateStats(
            @Param("userId") long userId,
            @Param("today") LocalDate today,
            @Param("remindDate") LocalDate remindDate,
            @Param("monthEnd") LocalDate monthEnd);

    @Select("SELECT * FROM membership_record WHERE id = #{id} AND user_id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    MembershipRecordEntity lockOwned(@Param("id") Long id, @Param("userId") long userId);
}
