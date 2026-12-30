package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.entity.TimeRecordEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/26 15:32
 */
public interface ITimeRecordMapper extends BaseMapper<TimeRecordEntity> {

    @Select("""
        SELECT category_id, date, SUM(end_minute - start_minute + 1) AS duration_minutes
        FROM time_record WHERE user_id = #{userId} AND is_deleted = 0
          AND date >= #{from} AND date < #{until}
        GROUP BY category_id, date ORDER BY date, category_id NULLS LAST
        """)
    List<TimeRecordEntity> dailyCategoryTotals(long userId, LocalDate from, LocalDate until);

    /** 串行化同一时迹的局部更新，合并时间时必须读取最新的有效记录。 */
    @Select("SELECT * FROM time_record WHERE id = #{id} AND user_id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    TimeRecordEntity lockOwned(@Param("id") Long id, @Param("userId") long userId);

    /** 主记录加锁后锁定当前有效明细，与独立运动编辑、删除互斥。 */
    @Select("""
        SELECT id, exercise_type_id, exercise_date, exercise_count, description
        FROM exercise_record WHERE time_record_id = #{timeRecordId} AND user_id = #{userId} AND is_deleted = 0
        ORDER BY id FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ExerciseRecordEntity> lockExercises(@Param("timeRecordId") Long timeRecordId, @Param("userId") long userId);

    /** 整日删除先按 ID 顺序锁定主记录。若等锁期间记录已移走，原日期条件会排除它。 */
    @Select("""
        SELECT id FROM time_record
        WHERE user_id = #{userId} AND date = #{date} AND is_deleted = 0
        ORDER BY id FOR UPDATE
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockDayIds(@Param("userId") long userId, @Param("date") LocalDate date);
}
