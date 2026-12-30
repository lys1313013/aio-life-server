package top.aiolife.record.mapper;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/** 年度报告只读授权来源。时间戳使用半开区间，避免对筛选列做日期转换。 */
@Mapper
public interface AnnualReportMapper {
    record Period(long userId, LocalDate from, LocalDate through, LocalDateTime until, int lastMinute) {}

    record Usage(LocalDate day, Long categoryId, int minutes) {}

    record Workout(LocalDate day, Long typeId) {}

    record Completion(LocalDate day, int total, String firstTitle) {}

    record Daily(LocalDate day, int total) {}

    record Visit(LocalDate day, int total, int cities) {}

    /** 闭区间相交的分钟只归给最先开始的时迹，同起点按 ID 升序。当天仅计已经过去的分钟。 */
    @Select("""
            WITH spans AS (
                SELECT date, category_id, start_minute, end_minute,
                       MAX(end_minute) OVER (PARTITION BY date ORDER BY start_minute, id
                           ROWS BETWEEN UNBOUNDED PRECEDING AND 1 PRECEDING) AS covered
                FROM time_record
                WHERE user_id = #{userId} AND is_deleted = 0 AND date BETWEEN #{from} AND #{through}
            ), durations AS (
                SELECT date, category_id,
                       LEAST(end_minute, CASE WHEN date = #{through} THEN #{lastMinute} ELSE 1439 END)
                       - GREATEST(start_minute, covered + 1) + 1 AS minutes
                FROM spans
            )
            SELECT date AS day, category_id, SUM(minutes)::int AS minutes
            FROM durations WHERE minutes > 0 GROUP BY date, category_id
            """)
    List<Usage> time(Period period);

    @Select("""
            SELECT DISTINCT exercise_date AS day, exercise_type_id AS type_id
            FROM exercise_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND exercise_count > 0
              AND exercise_date BETWEEN #{from} AND #{through}
            """)
    List<Workout> exercise(Period period);

    /** 平台作品按来源键合并，无来源键时保留各条本地记录。电影、剧集等统一按影视作品统计。 */
    String WORK_DAYS = """
            SELECT finish_date AS day, COUNT(*)::int AS total,
                   CASE WHEN finish_date = MIN(finish_date) OVER () THEN (ARRAY_AGG(title ORDER BY id))[1] END AS first_title
            FROM (
                SELECT DISTINCT ON (platform, external_key, CASE WHEN external_key IS NULL THEN id END)
                       id, title, finish_date
            """;

    String FINISHED = """
            user_id = #{userId} AND is_deleted = 0 AND status = 'completed'
              AND finish_date BETWEEN #{from} AND #{through}
            ORDER BY platform NULLS LAST, external_key NULLS LAST, CASE WHEN external_key IS NULL THEN id END NULLS LAST,
                     finish_date, id
            ) works GROUP BY finish_date ORDER BY finish_date
            """;

    @Select(WORK_DAYS + " FROM read_record WHERE type = 1 AND " + FINISHED)
    List<Completion> books(Period period);

    @Select(WORK_DAYS + " FROM movie WHERE " + FINISHED)
    List<Completion> movies(Period period);

    @Select("""
            SELECT create_time::date AS day, COUNT(*)::int AS total FROM thought
            WHERE user_id = #{userId} AND is_deleted = 0 AND hidden_content = 0
              AND create_time >= #{from} AND create_time < #{until}
            GROUP BY create_time::date
            """)
    List<Daily> thoughts(Period period);

    @Select("""
            SELECT create_time::date AS day, COUNT(*)::int AS total FROM memo
            WHERE user_id = #{userId} AND is_deleted = 0 AND hidden_content = 0
              AND create_time >= #{from} AND create_time < #{until}
            GROUP BY create_time::date
            """)
    List<Daily> memos(Period period);

    @Select("""
            SELECT completed_at::date AS day, COUNT(*)::int AS total FROM task
            WHERE user_id = #{userId} AND is_deleted = 0 AND status = 2
              AND completed_at >= #{from} AND completed_at < #{until}
            GROUP BY completed_at::date
            """)
    List<Daily> tasks(Period period);

    @Select("""
            SELECT completed_at::date AS day, COUNT(*)::int AS total FROM goal
            WHERE user_id = #{userId} AND is_deleted = 0 AND status = 'completed' AND parent_id IS NULL
              AND completed_at >= #{from} AND completed_at < #{until}
            GROUP BY completed_at::date
            """)
    List<Daily> goals(Period period);

    @Select("""
            SELECT event_date AS day, COUNT(*)::int AS total FROM event_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND event_date BETWEEN #{from} AND #{through}
            GROUP BY event_date
            """)
    List<Daily> events(Period period);

    @Select("""
            SELECT date AS day, COUNT(*)::int AS total FROM milestone
            WHERE user_id = #{userId} AND is_deleted = 0 AND date BETWEEN #{from} AND #{through}
            GROUP BY date
            """)
    List<Daily> milestones(Period period);

    /** 优先使用业务日期；没有日期的物品按实际录入时间统计，不将补录日重复计为记录日。 */
    String ITEMS = """
            SELECT day, COUNT(*)::int AS total,
                   CASE WHEN day = MIN(day) OVER () THEN (ARRAY_AGG(name ORDER BY id))[1] END AS first_title
            FROM (SELECT id, name, create_time, """;

    String ITEM_DATES = """
             WHERE user_id = #{userId} AND is_deleted = 0) items
            WHERE day BETWEEN #{from} AND #{through}
              AND (dated OR create_time < #{until})
            GROUP BY day ORDER BY day
            """;

    @Select(ITEMS + """
             COALESCE(purchase_date, create_time::date) AS day, purchase_date IS NOT NULL AS dated FROM device
            """ + ITEM_DATES)
    List<Completion> devices(Period period);

    @Select(ITEMS + """
             COALESCE(purchase_date, create_time::date) AS day, purchase_date IS NOT NULL AS dated FROM wardrobe_item
            """ + ITEM_DATES)
    List<Completion> clothes(Period period);

    @Select(ITEMS + """
             COALESCE(purchase_date, start_date, create_time::date) AS day,
             (purchase_date IS NOT NULL OR start_date IS NOT NULL) AS dated FROM household_item
            """ + ITEM_DATES)
    List<Completion> household(Period period);

    @Select("""
            SELECT create_time::date AS day, COUNT(*)::int AS total FROM wardrobe_outfit
            WHERE user_id = #{userId} AND is_deleted = 0
              AND create_time >= #{from} AND create_time < #{until}
            GROUP BY create_time::date
            """)
    List<Daily> outfits(Period period);

    @Select("""
            SELECT start_date AS day, COUNT(*)::int AS total FROM membership_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND start_date BETWEEN #{from} AND #{through}
            GROUP BY start_date
            """)
    List<Daily> memberships(Period period);

    /** 足迹按出发年归属。城市在年内首次出现时计一次，不需要查坐标、地名或备注。 */
    @Select("""
            SELECT day, COUNT(*)::int AS total, COUNT(*) FILTER (WHERE city IS NOT NULL AND visit = 1)::int AS cities
            FROM (SELECT start_date AS day, NULLIF(BTRIM(city), '') AS city,
                         ROW_NUMBER() OVER (PARTITION BY BTRIM(city) ORDER BY start_date, id) AS visit
                  FROM life_footprint WHERE user_id = #{userId} AND is_deleted = 0
                    AND start_date BETWEEN #{from} AND #{through}) visits
            GROUP BY day
            """)
    List<Visit> footprints(Period period);

    @Select("""
            SELECT DISTINCT status_date AS day, 1 AS total FROM daily_status_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND status_date BETWEEN #{from} AND #{through}
            """)
    List<Daily> statuses(Period period);

    @Select("""
            SELECT honor_date AS day, COUNT(*)::int AS total FROM honor_record
            WHERE user_id = #{userId} AND is_deleted = 0 AND is_public = 1 AND honor_date BETWEEN #{from} AND #{through}
            GROUP BY honor_date
            """)
    List<Daily> honors(Period period);
}
