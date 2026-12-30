package top.aiolife.record.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 生活成就只读取统计所需的日汇总和维度，不加载笔记、闪念、任务或评价正文。 */
public interface LifeAchievementMapper {
    record DayCount(LocalDate day, int total, int onTime) {}

    record CompletedGoal(LocalDate day, int allChildrenDone, LocalDate lastChildDay) {}

    record Event(LocalDate day, String city, String eventType, int reviewed) {}

    @Select("""
            SELECT create_time::date AS day, COUNT(*)::int AS total, 0 AS on_time
            FROM thought
            WHERE user_id = #{userId} AND is_deleted = 0 AND create_time < (#{today}::date + 1)
            GROUP BY create_time::date ORDER BY day
            """)
    List<DayCount> thoughtDays(@Param("userId") long userId, @Param("today") LocalDate today);

    @Select("""
            SELECT create_time::date AS day, COUNT(*)::int AS total, 0 AS on_time
            FROM memo
            WHERE user_id = #{userId} AND is_deleted = 0 AND create_time < (#{today}::date + 1)
            GROUP BY create_time::date ORDER BY day
            """)
    List<DayCount> memoDays(@Param("userId") long userId, @Param("today") LocalDate today);

    @Select("""
            SELECT completed_at::date AS day, COUNT(*)::int AS total,
                   COUNT(*) FILTER (WHERE completed_at::date <= due_date)::int AS on_time
            FROM task
            WHERE user_id = #{userId} AND is_deleted = 0 AND status = 2
              AND completed_at < (#{today}::date + 1)
            GROUP BY completed_at::date ORDER BY day
            """)
    List<DayCount> taskDays(@Param("userId") long userId, @Param("today") LocalDate today);

    /** 子目标完成时间在未来时保留这条子目标，防止误判为已经全部完成。 */
    @Select("""
            SELECT parent.completed_at::date AS day,
                   CASE WHEN COUNT(child.id) >= 3 AND BOOL_AND(child.status = 'completed'
                            AND (child.completed_at IS NULL OR child.completed_at < (#{today}::date + 1)))
                        THEN 1 ELSE 0 END AS all_children_done,
                   CASE WHEN COUNT(child.completed_at) = COUNT(child.id)
                        THEN MAX(child.completed_at)::date END AS last_child_day
            FROM goal parent
            LEFT JOIN goal child ON child.parent_id = parent.id
                  AND child.user_id = parent.user_id AND child.is_deleted = 0
            WHERE parent.user_id = #{userId} AND parent.is_deleted = 0 AND parent.parent_id IS NULL
              AND parent.status = 'completed'
              AND (parent.completed_at IS NULL OR parent.completed_at < (#{today}::date + 1))
            GROUP BY parent.id, parent.completed_at
            ORDER BY day NULLS LAST, parent.id
            """)
    List<CompletedGoal> completedGoals(@Param("userId") long userId, @Param("today") LocalDate today);

    @Select("""
            SELECT event_date AS day, city, event_type,
                   CASE WHEN review COLLATE "C" ~ '[^[:space:]　]' THEN 1 ELSE 0 END AS reviewed
            FROM event_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND event_date <= #{today}
            ORDER BY event_date, id
            """)
    List<Event> events(@Param("userId") long userId, @Param("today") LocalDate today);

    @Select("""
            SELECT date FROM milestone
            WHERE user_id = #{userId} AND is_deleted = 0 AND date <= #{today}
            ORDER BY date, id
            """)
    List<LocalDate> milestoneDays(@Param("userId") long userId, @Param("today") LocalDate today);
}
