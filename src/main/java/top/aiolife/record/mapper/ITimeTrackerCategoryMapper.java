package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.TimeTrackerCategoryEntity;

/**
 * 时间追踪-分类配置表(TimeTrackerCategory) Mapper 接口
 *
 * @author Lys1313013
 * @since 2026-03-07
 */
@Mapper
public interface ITimeTrackerCategoryMapper extends BaseMapper<TimeTrackerCategoryEntity> {

    /** 与分类层级写入按同一主键顺序加锁。 */
    @Select("""
            SELECT id FROM time_tracker_category
            WHERE user_id IS NULL AND is_deleted = 0
            ORDER BY id FOR UPDATE
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockPublicCategories();
}
