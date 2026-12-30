package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;
import top.aiolife.record.pojo.vo.TimeTrackerCategoryOrderVO;

/**
 * 时间追踪-分类配置表(TimeTrackerCategory) Mapper 接口
 *
 * @author Lys1313013
 * @since 2026-03-07
 */
@Mapper
public interface ITimeTrackerCategoryMapper extends BaseMapper<TimeTrackerCategoryEntity> {

    /** 全部有效分类按主键顺序加锁，防止并发调整层级形成环。 */
    @Select("SELECT id FROM time_tracker_category WHERE is_deleted = 0 ORDER BY id FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockHierarchy();

    /** 与分类层级写入按同一主键顺序加锁。 */
    @Select("""
            SELECT id FROM time_tracker_category
            WHERE user_id IS NULL AND is_deleted = 0
            ORDER BY id FOR UPDATE
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockPublicCategories();

    /** 按层级写入相同的主键顺序锁定提交的原始分类及本人的已有覆盖。 */
    @Select("""
            <script>
            SELECT id, user_id, template_id, sort_order, is_track_time, is_enabled
            FROM time_tracker_category
            WHERE is_deleted = 0 AND (
                (template_id IS NULL AND (user_id IS NULL OR user_id = #{userId}) AND id IN
                 <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>)
                OR (user_id = #{userId} AND template_id IN
                 <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>)
            )
            ORDER BY id FOR UPDATE
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<TimeTrackerCategoryEntity> lockOrderTargets(@Param("userId") long userId, @Param("ids") Collection<Long> ids);

    /** 仅更新本人私有分类和已有覆盖的排序及审计字段。 */
    @Update("""
            <script>
            UPDATE time_tracker_category AS c
            SET sort_order = v.sort_order, update_user = #{userId}, update_time = #{now}
            FROM (VALUES
              <foreach collection="rows" item="r" separator=",">(#{r.id}, #{r.sortOrder})</foreach>
            ) AS v(id, sort_order)
            WHERE c.id = v.id AND c.user_id = #{userId} AND c.is_deleted = 0
            </script>
            """)
    int updateOrders(
            @Param("userId") long userId,
            @Param("rows") List<TimeTrackerCategoryOrderVO> rows,
            @Param("now") LocalDateTime now);

    /** 等待模板锁期间另一事务可能刚建好覆盖，冲突时只更新排序，保留其余个性化设置。 */
    @Insert("""
            <script>
            INSERT INTO time_tracker_category
                (id, user_id, template_id, inherit_parent, is_track_time, is_enabled, sort_order,
                 create_user, create_time, update_user, update_time)
            VALUES
              <foreach collection="rows" item="r" separator=",">
                (#{r.id}, #{userId}, #{r.templateId}, 1, #{r.isTrackTime}, #{r.isEnabled}, #{r.sortOrder},
                 #{userId}, #{now}, #{userId}, #{now})
              </foreach>
            ON CONFLICT (user_id, template_id) WHERE is_deleted = 0 AND template_id IS NOT NULL
            DO UPDATE SET sort_order = EXCLUDED.sort_order, update_user = EXCLUDED.update_user,
                          update_time = EXCLUDED.update_time
            </script>
            """)
    int insertOrderOverrides(
            @Param("userId") long userId,
            @Param("rows") List<TimeTrackerCategoryEntity> rows,
            @Param("now") LocalDateTime now);
}
