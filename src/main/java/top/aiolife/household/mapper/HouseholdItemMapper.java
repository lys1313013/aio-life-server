package top.aiolife.household.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.core.mybatis.ItemOrderSql;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.household.pojo.entity.HouseholdItemEntity;

@Mapper
public interface HouseholdItemMapper extends BaseMapper<HouseholdItemEntity> {

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT id, is_pinned, sort_order FROM (
              SELECT id, 0 AS is_pinned, sort_order FROM household_item
            """ + ItemOrderSql.LOCK + """
            ORDER BY sort_order, id DESC
            """)
    List<ItemOrder.Row> lockOrder(@Param("userId") long userId);

    @Update("<script>UPDATE household_item" + ItemOrderSql.UPDATE)
    int updateOrder(@Param("userId") long userId, @Param("changes") List<ItemOrder.Change> changes);

    @Select("SELECT * FROM household_item WHERE id = #{id} AND user_id = #{user} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    HouseholdItemEntity lockOwned(long user, long id);

    @Select("SELECT * FROM household_item WHERE user_id = #{user} AND source_platform = #{platform}"
            + " AND source_order_id = #{orderId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<HouseholdItemEntity> lockCaptureOrder(long user, String platform, String orderId);
}
