package top.aiolife.record.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 设备成就只读取统计字段，配置和照片只判断是否存在，类型沿用设备记录保存的字典 ID。 */
public interface DeviceAchievementMapper {
    record Device(
            LocalDate day,
            String typeId,
            int configured,
            int photographed,
            LocalDate purchaseDate,
            LocalDate endDate,
            BigDecimal price,
            String status,
            int rating) {}

    @Select("""
            SELECT d.create_time::date AS day, t.id::text AS type_id,
                   CASE WHEN d.spec COLLATE "C" ~ '[^[:space:]　]' THEN 1 ELSE 0 END AS configured,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM attachment a
                       WHERE a.biz_type = 'device_cover' AND a.biz_id = d.id
                         AND a.user_id = d.user_id AND a.is_deleted = 0
                   ) THEN 1 ELSE 0 END AS photographed,
                   d.purchase_date, d.end_date, d.purchase_price AS price, d.status, d.rating
            FROM device d
            LEFT JOIN user_dict_data t ON t.id::text = d.type AND t.dict_type = 'device_type'
              AND t.template_id IS NULL AND t.is_deleted = 0 AND (t.user_id IS NULL OR t.user_id = d.user_id)
            WHERE d.user_id = #{userId} AND d.is_deleted = 0 AND d.create_time < (#{today}::date + 1)
            ORDER BY d.create_time, d.id
            """)
    List<Device> devices(@Param("userId") long userId, @Param("today") LocalDate today);
}
