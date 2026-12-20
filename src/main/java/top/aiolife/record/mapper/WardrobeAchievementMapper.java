package top.aiolife.record.mapper;

import java.time.LocalDate;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;

/** 衣橱回算只读取统计字段。照片按衣物判断是否已绑定，不读取附件内容或地址。 */
public interface WardrobeAchievementMapper {
    @Getter
    @Setter
    class Garment {
        private LocalDate day;
        private Long categoryId;
        private String color;
        private List<String> season;
        private int photographed;
        private int rating;
        private String status;
        private LocalDate purchaseDate;
    }

    @Results(@Result(column = "season", property = "season", typeHandler = StringListJsonTypeHandler.class))
    @Select("""
            SELECT w.create_time::date AS day, c.id AS category_id, w.color, w.season,
                   CASE WHEN EXISTS (
                       SELECT 1 FROM attachment a
                       WHERE a.biz_type = 'wardrobe_item_cover' AND a.biz_id = w.id
                         AND a.user_id = w.user_id AND a.is_deleted = 0
                   ) THEN 1 ELSE 0 END AS photographed,
                   w.rating, w.status, w.purchase_date
            FROM wardrobe_item w
            LEFT JOIN wardrobe_category c ON c.id = w.category_id AND c.is_deleted = 0
              AND (c.user_id IS NULL OR c.user_id = w.user_id)
            WHERE w.user_id = #{userId} AND w.is_deleted = 0 AND w.create_time < (#{today}::date + 1)
            ORDER BY w.create_time, w.id
            """)
    List<Garment> garments(@Param("userId") long userId, @Param("today") LocalDate today);
}
