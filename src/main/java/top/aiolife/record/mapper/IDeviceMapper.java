package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.vo.DeviceStatisticsVO;

import java.util.List;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/04 19:21
 */
public interface IDeviceMapper extends BaseMapper<DeviceEntity> {

    @Select("""
            WITH owned AS (
                SELECT id, type, status, name, spec, remark, purchase_price, purchase_date, end_date
                FROM device
                WHERE user_id = #{userId} AND is_deleted = 0
            ), matched AS (
                SELECT id FROM owned
                ${ew.customSqlSegment}
            )
            SELECT CASE WHEN GROUPING(owned.type) = 1 THEN '' ELSE owned.type END AS type,
                   CAST(COUNT(matched.id) AS INT) AS count,
                   CAST(CASE WHEN COUNT(matched.id) = 0 THEN 0
                        ELSE SUM(owned.purchase_price) FILTER (WHERE matched.id IS NOT NULL) END
                        AS DECIMAL(38, 2)) AS amount,
                   CAST(CASE WHEN COUNT(matched.id) = 0 THEN 0 ELSE SUM(owned.purchase_price
                       / GREATEST(1, COALESCE(owned.end_date, CURRENT_DATE) - owned.purchase_date))
                       FILTER (WHERE matched.id IS NOT NULL AND owned.purchase_date IS NOT NULL) END
                       AS DECIMAL(38, 2)) AS daily_cost,
                   CAST(COUNT(matched.id) FILTER (WHERE owned.status = '1') AS INT) AS using_count,
                   CAST(COUNT(matched.id) FILTER (WHERE owned.status = '4') AS INT) AS idle_count,
                   CAST(COUNT(matched.id) FILTER (WHERE owned.status = '2') AS INT) AS damaged_count,
                   CAST(COUNT(matched.id) FILTER (WHERE owned.status = '3') AS INT) AS given_count
            FROM owned LEFT JOIN matched ON matched.id = owned.id
            GROUP BY GROUPING SETS ((), (owned.type))
            HAVING GROUPING(owned.type) = 1 OR NULLIF(owned.type, '') IS NOT NULL
            """)
    List<DeviceStatisticsVO> statistics(@Param("userId") long userId,
                                       @Param(Constants.WRAPPER) LambdaQueryWrapper<DeviceEntity> filter);

    @Select("SELECT * FROM device WHERE id = #{id} AND user_id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    DeviceEntity lockOwned(@Param("userId") long userId, @Param("id") long id);

    /** 当前读：用户行锁后读取订单物品，避免并发提交看到旧快照。 */
    @Select("SELECT * FROM device WHERE user_id = #{userId} AND source_platform = #{platform}"
            + " AND source_order_id = #{orderId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<DeviceEntity> lockCaptureOrder(@Param("userId") long userId,
            @Param("platform") String platform, @Param("orderId") String orderId);
}
