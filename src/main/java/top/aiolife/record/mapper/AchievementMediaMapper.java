package top.aiolife.record.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** 仅取作品关联键和日期区间，不读取标题、笔记、封面或附件。 */
@Mapper
public interface AchievementMediaMapper {
    record Completion(String kind, long id, String platform, String externalKey,
                      LocalDate startDate, LocalDate finishDate) {}

    record ReadingSpan(long id, String platform, String externalKey, LocalDate date,
                       int startMinute, int endMinute) {}

    record RankingItem(long listId, String listKey, String externalKey) {}

    @Select("""
        SELECT 'book' AS kind, id, platform, external_key, start_date, finish_date
        FROM read_record
        WHERE user_id = #{userId} AND is_deleted = 0 AND type = 1 AND status = 'completed'
          AND (finish_date IS NULL OR finish_date <= #{today})
        UNION ALL
        SELECT CASE type WHEN 1 THEN 'film' ELSE 'series' END, id, platform, external_key, start_date, finish_date
        FROM movie
        WHERE user_id = #{userId} AND is_deleted = 0 AND type IN (1, 2) AND status = 'completed'
          AND (finish_date IS NULL OR finish_date <= #{today})
        """)
    List<Completion> completions(@Param("userId") long userId, @Param("today") LocalDate today);

    @Select("""
        SELECT b.id, b.platform, b.external_key, t.date, t.start_minute, t.end_minute
        FROM time_record t
        JOIN read_record b ON b.id = t.relate_id AND b.user_id = t.user_id AND b.is_deleted = 0 AND b.type = 1
        WHERE t.user_id = #{userId} AND t.is_deleted = 0 AND t.relate_type = 1 AND t.date <= #{today}
        ORDER BY t.date, t.id
        """)
    List<ReadingSpan> readingSpans(@Param("userId") long userId, @Param("today") LocalDate today);

    /** 仅取同步成功的豆瓣公共榜单。不同期次在应用层按榜单 ID 分别核验完整性。 */
    @Select("""
        SELECT l.id AS list_id, l.list_key, w.external_key
        FROM ranking_list l
        JOIN ranking_list_item i ON i.ranking_list_id = l.id AND i.is_deleted = 0
        JOIN creative_work w ON w.id = i.creative_work_id AND w.is_deleted = 0 AND w.platform = 'douban'
        WHERE l.publisher_code = 'douban' AND l.is_deleted = 0 AND l.last_sync_time IS NOT NULL
          AND w.external_key IS NOT NULL AND w.external_key <> ''
          AND ((l.list_key = 'book_top250' AND w.resource_type = 'book_subject')
            OR (l.list_key = 'movie_top250' AND w.resource_type = 'movie_subject'))
        """)
    List<RankingItem> rankings();
}
