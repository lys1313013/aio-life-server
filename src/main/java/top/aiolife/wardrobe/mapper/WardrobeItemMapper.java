package top.aiolife.wardrobe.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.ResultMap;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.core.constant.ItemRating;
import top.aiolife.core.mybatis.ItemOrderSql;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.order.ItemOrder;
import top.aiolife.wardrobe.pojo.dto.WardrobeCategoryCount;
import top.aiolife.wardrobe.pojo.dto.WardrobeStatsAggregate;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;

/**
 * 衣柜衣物 Mapper
 */
@Mapper
public interface WardrobeItemMapper extends BaseMapper<WardrobeItemEntity> {

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT id, is_pinned, sort_order FROM (
              SELECT id, is_pinned, sort_order, create_time FROM wardrobe_item
            """ + ItemOrderSql.LOCK + """
            ORDER BY is_pinned DESC, sort_order, create_time DESC NULLS LAST, id DESC
            """)
    List<ItemOrder.Row> lockOrder(@Param("userId") long userId);

    @Update("<script>UPDATE wardrobe_item" + ItemOrderSql.UPDATE_WITH_PIN)
    int updateOrder(@Param("userId") long userId, @Param("changes") List<ItemOrder.Change> changes);


    /** 关联写入和衣物删除均先按 ID 升序锁衣物，再修改搭配。 */
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            <script>
            SELECT id FROM wardrobe_item WHERE user_id=#{userId} AND is_deleted=0 AND id IN
              <foreach collection="ids" item="id" open="(" close=")" separator=",">#{id}</foreach>
            ORDER BY id FOR UPDATE
            </script>
            """)
    List<Long> lockOutfitItems(@Param("userId") long userId, @Param("ids") List<Long> ids);

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT o.id FROM wardrobe_outfit o JOIN wardrobe_outfit_item i
              ON i.outfit_id=o.id AND i.user_id=o.user_id AND i.is_deleted=0
            WHERE o.user_id=#{userId} AND o.is_deleted=0 AND i.item_id=#{itemId}
            ORDER BY o.id FOR UPDATE OF o
            """)
    List<Long> lockItemOutfits(@Param("userId") long userId, @Param("itemId") long itemId);

    /** 换图仅重置这件衣物的取景，避免其他终端用旧版搭配重新写入。 */
    @Update("""
            WITH changed AS (
              UPDATE wardrobe_outfit_item SET flat_layout=flat_layout - 'frame', wear_layout=wear_layout - 'frame',
                     update_user=#{userId}, update_time=CURRENT_TIMESTAMP
              WHERE user_id=#{userId} AND item_id=#{itemId} AND is_deleted=0 RETURNING outfit_id
            )
            UPDATE wardrobe_outfit SET version=version+1, update_user=#{userId}, update_time=CURRENT_TIMESTAMP
            WHERE user_id=#{userId} AND is_deleted=0 AND id IN (SELECT outfit_id FROM changed)
            """)
    int resetOutfitFrames(@Param("userId") long userId, @Param("itemId") long itemId);

    String FILTER = """
            FROM wardrobe_item
            WHERE user_id = #{userId} AND is_deleted = 0
            <if test="query.categoryId != null">AND category_id = #{query.categoryId}</if>
            <if test="query.keyword != null and !query.keyword.isEmpty()">
                AND (strpos(lower(name), lower(#{query.keyword})) > 0
                  OR strpos(lower(color), lower(#{query.keyword})) > 0
                  OR strpos(lower(brand), lower(#{query.keyword})) > 0)
            </if>
            """;

    String SEASON_MATCH = """
            <choose>
              <when test="query.season != null and !query.season.isEmpty()">
                jsonb_exists_any(season, ARRAY[
                  <foreach collection="query.season" item="value" separator=",">#{value}</foreach>
                ]::text[])
              </when>
              <otherwise>TRUE</otherwise>
            </choose>
            """;

    /** 按分类和关键词统计各季件数，跨季衣物在筛选后的件数和总价中仅计一次。 */
    @Select("""
            <script>
            SELECT COUNT(*) FILTER (WHERE matched) AS totalCount,
                   COALESCE(SUM(purchase_price) FILTER (WHERE matched), 0) AS totalValue,
                   COUNT(*) FILTER (WHERE jsonb_exists(season, '春')) AS springCount,
                   COUNT(*) FILTER (WHERE jsonb_exists(season, '夏')) AS summerCount,
                   COUNT(*) FILTER (WHERE jsonb_exists(season, '秋')) AS autumnCount,
                   COUNT(*) FILTER (WHERE jsonb_exists(season, '冬')) AS winterCount
            FROM (SELECT season, purchase_price,
            """ + SEASON_MATCH + " AS matched " + FILTER + ") filtered </script>")
    WardrobeStatsAggregate aggregateStats(@Param("userId") long userId, @Param("query") WardrobeItemQuery query);

    String RATING_SORT_VALUE = "NULLIF(rating, " + ItemRating.UNRATED + ")";

    /** 固定排序表达式，价格为零仍参与排序，同值按默认顺序稳定翻页。 */
    @ResultMap("wardrobeItemResult")
    @Select("<script> SELECT * " + FILTER + " AND " + SEASON_MATCH + """
            ORDER BY is_pinned DESC,
            <choose>
                <when test="query.sort != null and query.sort.name() == 'RATING_DESC'">
            """ + RATING_SORT_VALUE + " DESC NULLS LAST, </when>" + """
                <when test="query.sort != null and query.sort.name() == 'RATING_ASC'">
            """ + RATING_SORT_VALUE + " ASC NULLS LAST, </when>" + """
                <when test="query.sort != null and query.sort.name() == 'PRICE_DESC'">purchase_price DESC NULLS LAST,</when>
                <when test="query.sort != null and query.sort.name() == 'PRICE_ASC'">purchase_price ASC NULLS LAST,</when>
                <otherwise>sort_order ASC,</otherwise>
            </choose>
            create_time DESC NULLS LAST, id DESC
            LIMIT #{query.pageSize} OFFSET #{offset}
            </script>
            """)
    List<WardrobeItemEntity> selectItemsPage(@Param("userId") long userId, @Param("query") WardrobeItemQuery query,
                                             @Param("offset") long offset);

    /** 类型栏按实际使用的分类区分同名款式，未分类衣物仅出现在全部页。 */
    @Select("""
            SELECT DISTINCT item.category_id
            FROM wardrobe_item item
            JOIN wardrobe_category category ON category.id = item.category_id
            WHERE item.user_id = #{userId} AND item.is_deleted = 0
              AND category.is_deleted = 0 AND (category.user_id IS NULL OR category.user_id = #{userId})
            ORDER BY item.category_id
            """)
    List<Long> selectUsedCategoryIds(@Param("userId") long userId);

    /** 按 ID 聚合后再解析可见名称，避免数据库排序规则合并大小写或尾空格不同的名称。 */
    @Select("""
            SELECT category.name AS categoryName, totals.itemCount
            FROM (
                SELECT category_id, COUNT(*) AS itemCount
                FROM wardrobe_item
                WHERE user_id = #{userId} AND is_deleted = 0
                GROUP BY category_id
            ) totals
            LEFT JOIN wardrobe_category category ON category.id = totals.category_id
                AND category.is_deleted = 0
                AND (category.user_id IS NULL OR category.user_id = #{userId})
            """)
    List<WardrobeCategoryCount> aggregateCategoryCounts(@Param("userId") long userId);

    /** 当前读：用户行锁后读取订单物品，避免并发提交看到旧快照。 */
    @Results(id = "wardrobeItemResult", value = {
            @Result(column = "season", property = "season", typeHandler = StringListJsonTypeHandler.class)
    })
    @Select("SELECT * FROM wardrobe_item WHERE user_id = #{userId} AND source_platform = #{platform}"
            + " AND source_order_id = #{orderId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<WardrobeItemEntity> lockCaptureOrder(@Param("userId") long userId,
            @Param("platform") String platform, @Param("orderId") String orderId);
}
