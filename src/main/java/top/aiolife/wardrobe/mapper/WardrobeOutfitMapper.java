package top.aiolife.wardrobe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.core.mybatis.ItemOrderSql;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.wardrobe.pojo.entity.WardrobeOutfitEntity;
import top.aiolife.wardrobe.pojo.query.WardrobeOutfitQuery;

@Mapper
public interface WardrobeOutfitMapper extends BaseMapper<WardrobeOutfitEntity> {
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT id, 0 AS is_pinned, sort_order FROM (
              SELECT id, sort_order, update_time FROM wardrobe_outfit
            """ + ItemOrderSql.LOCK + """
            ORDER BY sort_order, update_time DESC, id DESC
            """)
    List<ItemOrder.Row> lockOrder(@Param("userId") long userId);

    /** 保留内容版本和更新时间，避免改变最近使用的场景及同分搭配的先后次序。 */
    @Update("<script>UPDATE wardrobe_outfit" + ItemOrderSql.UPDATE_POSITION_ONLY)
    int updateOrder(@Param("userId") long userId, @Param("changes") List<ItemOrder.Change> changes);

    String SCOPE = """
            FROM wardrobe_outfit o
            WHERE o.user_id = #{userId} AND o.is_deleted = 0
            <if test="query.itemId != null">
              AND EXISTS (SELECT 1 FROM wardrobe_outfit_item i
                          WHERE i.user_id=o.user_id AND i.outfit_id=o.id AND i.is_deleted=0 AND i.item_id=#{query.itemId})
            </if>
            <if test="query.season != null and !query.season.isEmpty()">
              AND jsonb_exists_any(o.season, ARRAY[
                <foreach collection="query.season" item="value" separator=",">#{value}</foreach>
              ]::text[])
            </if>
            <if test="query.keyword != null and !query.keyword.isEmpty()">
              AND (strpos(lower(o.name), lower(#{query.keyword})) > 0
                OR EXISTS (SELECT 1 FROM jsonb_array_elements_text(o.scene) AS s(label)
                           WHERE strpos(lower(s.label), lower(#{query.keyword})) > 0)
                OR EXISTS (
                  SELECT 1 FROM wardrobe_outfit_item i
                  JOIN wardrobe_item w ON w.id=i.item_id AND w.user_id=i.user_id AND w.is_deleted=0
                  LEFT JOIN wardrobe_category c ON c.id=w.category_id AND c.is_deleted=0 AND (c.user_id IS NULL OR c.user_id=w.user_id)
                  LEFT JOIN wardrobe_category p ON p.id=c.parent_id AND p.is_deleted=0 AND (p.user_id IS NULL OR p.user_id=w.user_id)
                  WHERE i.outfit_id=o.id AND i.user_id=o.user_id AND i.is_deleted=0
                    AND (strpos(lower(w.name), lower(#{query.keyword})) > 0
                      OR strpos(lower(w.brand), lower(#{query.keyword})) > 0
                      OR strpos(lower(w.color), lower(#{query.keyword})) > 0
                      OR strpos(lower(c.name), lower(#{query.keyword})) > 0
                      OR strpos(lower(p.name), lower(#{query.keyword})) > 0)))
            </if>
            """;
    // pgJDBC 用 ?? 转义 PostgreSQL 的 ?| 运算符，保留 GIN 索引支持。
    String SCENE = """
            <if test="query.scene != null and !query.scene.isEmpty()">
              AND o.scene IS NOT NULL AND o.scene ??| ARRAY[
                <foreach collection="query.scene" item="label" separator=",">#{label}</foreach>
              ]::text[]
            </if>
            """;

    @Select("<script> SELECT count(*) " + SCOPE + SCENE + "</script>")
    long countMatching(@Param("userId") long userId, @Param("query") WardrobeOutfitQuery query);

    @Select("<script> SELECT s.label FROM (SELECT o.scene, o.update_time " + SCOPE + """
            AND o.scene IS NOT NULL) matched
            CROSS JOIN LATERAL jsonb_array_elements_text(matched.scene) AS s(label)
            GROUP BY s.label ORDER BY max(matched.update_time) DESC, s.label
            </script>
            """)
    List<String> scenes(@Param("userId") long userId, @Param("query") WardrobeOutfitQuery query);

    @Results({
        @Result(column = "scene", property = "scene", typeHandler = StringListJsonTypeHandler.class),
        @Result(column = "season", property = "season", typeHandler = StringListJsonTypeHandler.class)
    })
    @Select("<script> SELECT o.* " + SCOPE + SCENE + """
            ORDER BY
            <choose>
              <when test="query.sort == 'RATING_DESC'">NULLIF(o.rating,0) DESC NULLS LAST,</when>
              <when test="query.sort == 'RATING_ASC'">NULLIF(o.rating,0) ASC NULLS LAST,</when>
              <otherwise>o.sort_order,</otherwise>
            </choose>
            o.update_time DESC, o.id DESC LIMIT #{query.pageSize} OFFSET #{offset}
            </script>
            """)
    List<WardrobeOutfitEntity> page(
            @Param("userId") long userId, @Param("query") WardrobeOutfitQuery query, @Param("offset") long offset);
}
