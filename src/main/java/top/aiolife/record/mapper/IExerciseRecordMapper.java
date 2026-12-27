package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.dto.ExerciseStatisticsDTO;
import top.aiolife.record.pojo.dto.ExerciseTypeUsageDTO;
import top.aiolife.record.pojo.entity.ExerciseRecordEntity;
import top.aiolife.record.pojo.query.ExerciseStatisticsQuery;
import top.aiolife.record.pojo.vo.ExerciseStatisticsPointVO;

import java.time.LocalDate;
import java.util.List;

/**
 * 运动记录Mapper接口
 *
 * @author Lys
 * @date 2025-11-29 18:40
 */
public interface IExerciseRecordMapper extends BaseMapper<ExerciseRecordEntity> {
    @Select("""
            SELECT DISTINCT exercise_date FROM exercise_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND exercise_date <= #{today}
            ORDER BY exercise_date DESC
            """)
    List<LocalDate> selectExerciseDaysThrough(@Param("userId") long userId, @Param("today") LocalDate today);

    /** 按实际运动日期和使用天数排序，同一天的多组动作只计一天，避免组数偏向力量训练。 */
    @Select("""
            SELECT exercise_type_id,
                   ROW_NUMBER() OVER (ORDER BY last_date DESC, last_id DESC)::integer AS recent_rank,
                   CASE WHEN days >= 2 THEN
                     ROW_NUMBER() OVER (ORDER BY days DESC, last_date DESC, last_id DESC)::integer
                   END AS frequent_rank
            FROM (
              SELECT exercise_type_id, MAX(exercise_date) AS last_date, MAX(id) AS last_id,
                     COUNT(DISTINCT exercise_date) AS days
              FROM exercise_record
              WHERE user_id = #{userId} AND is_deleted = 0 AND exercise_type_id IS NOT NULL
              GROUP BY exercise_type_id
            ) usage
            """)
    List<ExerciseTypeUsageDTO> selectTypeUsage(long userId);

    /** 全历史按日期和类型聚合；无明细条数上限，筛选与列表一致。 */
    @Select("""
            <script>
            SELECT exercise_type_id, exercise_date,
                   COALESCE(SUM(exercise_count), 0) AS exercise_count, COUNT(*) AS record_count
            FROM exercise_record
            WHERE user_id = #{userId} AND is_deleted = 0
            <if test="typeIds != null">
              AND exercise_type_id IN
              <foreach collection="typeIds" item="typeId" open="(" separator="," close=")">#{typeId}</foreach>
            </if>
            <if test="filters.startDate != null and filters.startDate != ''">AND exercise_date &gt;= #{filters.startDate}</if>
            <if test="filters.endDate != null and filters.endDate != ''">AND exercise_date &lt;= #{filters.endDate}</if>
            <if test="filters.description != null and filters.description != ''">AND description ILIKE CONCAT('%', CAST(#{filters.description} AS text), '%')</if>
            GROUP BY exercise_type_id, exercise_date
            ORDER BY exercise_date DESC, MAX(id) DESC
            </script>
            """)
    List<ExerciseStatisticsPointVO> selectStatisticsSummary(@Param("userId") Long userId,
                                                          @Param("filters") ExerciseStatisticsQuery filters,
                                                          @Param("typeIds") List<Long> typeIds);

    @Select("""
            SELECT exercise_date FROM exercise_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND exercise_type_id IS NOT NULL
              AND exercise_date <= #{lastDate}
            GROUP BY exercise_date ORDER BY exercise_date DESC LIMIT #{limit}
            """)
    List<LocalDate> selectDashboardDates(@Param("userId") Long userId,
                                       @Param("lastDate") LocalDate lastDate, @Param("limit") int limit);

    @Select("""
            <script>
            SELECT exercise_type_id, exercise_date, COALESCE(SUM(exercise_count), 0) AS exercise_count
            FROM exercise_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND exercise_type_id IS NOT NULL
              AND exercise_date IN
              <foreach collection="dates" item="date" open="(" separator="," close=")">#{date}</foreach>
            GROUP BY exercise_type_id, exercise_date ORDER BY exercise_date DESC, exercise_type_id
            </script>
            """)
    List<ExerciseStatisticsDTO> selectDashboardTotals(@Param("userId") Long userId,
                                                     @Param("dates") List<LocalDate> dates);

    /** 每个类型独立取四个历史运动日，用 UNION ALL 一次查询。 */
    @Select("""
            <script>
            SELECT exercise_type_id, exercise_date, exercise_count FROM (
                <foreach collection="typeIds" item="typeId" separator=" UNION ALL ">
                (SELECT exercise_type_id, exercise_date, COALESCE(SUM(exercise_count), 0) AS exercise_count
                 FROM exercise_record
                 WHERE user_id = #{userId} AND is_deleted = 0
                   AND exercise_date &lt; #{beforeDate} AND exercise_type_id = #{typeId}
                 GROUP BY exercise_type_id, exercise_date
                 ORDER BY exercise_date DESC LIMIT 4)
                </foreach>
            ) history ORDER BY exercise_type_id, exercise_date DESC
            </script>
            """)
    List<ExerciseStatisticsDTO> selectDashboardHistory(@Param("userId") Long userId,
                                                       @Param("typeIds") List<Long> typeIds,
                                                       @Param("beforeDate") LocalDate beforeDate);
}
