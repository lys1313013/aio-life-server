package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.ReadRecordEntity;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;

@Mapper
public interface ReadRecordMapper extends BaseMapper<ReadRecordEntity> {
    static void filterRanking(LambdaQueryWrapper<ReadRecordEntity> wrapper, Long listId) {
        if (listId != null) {
            wrapper.exists("""
                SELECT 1 FROM ranking_list_item i JOIN ranking_list l ON l.id=i.ranking_list_id AND l.is_deleted=0
                JOIN creative_work w ON w.id=i.creative_work_id AND w.is_deleted=0
                WHERE w.resource_type={1} AND w.platform=read_record.platform
                  AND w.external_key=read_record.external_key AND i.is_deleted=0 AND l.id={0}
                """, listId, MediaType.BOOK.resourceType());
        }
    }

    /** 首页按实际阅读时间排序，书籍资料修改不影响顺序。 */
    static void applyHomeOrder(LambdaQueryWrapper<ReadRecordEntity> wrapper) {
        wrapper.last("""
                ORDER BY CASE status WHEN 'in_progress' THEN 1 WHEN 'not_started' THEN 2
                                     WHEN 'completed' THEN 3 ELSE 4 END,
                         CASE WHEN status = 'in_progress' THEN COALESCE(
                             (SELECT MAX(t.date + t.end_minute * INTERVAL '1 minute')
                                FROM time_record t
                               WHERE t.user_id = read_record.user_id AND t.is_deleted = 0
                                 AND t.relate_type = 1 AND t.relate_id = read_record.id),
                             start_date, create_time)
                              WHEN status = 'completed' THEN finish_date END DESC NULLS LAST,
                         create_time DESC NULLS LAST, id DESC
                """);
    }

    /** 固定排序表达式只在 Mapper 中维护；ID 兜底保证跨页顺序稳定。 */
    static void applyPageOrder(LambdaQueryWrapper<ReadRecordEntity> wrapper, boolean inProgressFirst) {
        String statusOrder = inProgressFirst
                ? "WHEN 'in_progress' THEN 1 WHEN 'not_started' THEN 2 WHEN 'completed' THEN 3 WHEN 'on_hold' THEN 4"
                : "WHEN 'not_started' THEN 1 WHEN 'in_progress' THEN 2 WHEN 'completed' THEN 3 WHEN 'on_hold' THEN 4";
        wrapper.last("ORDER BY CASE status " + statusOrder
                + " ELSE 0 END, finish_date DESC NULLS LAST, create_time DESC NULLS LAST, id DESC");
    }

    @Select("SELECT * FROM read_record WHERE user_id=#{userId} AND id=#{id} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    ReadRecordEntity captureLockOwned(@Param("userId") long userId, @Param("id") long id);

    @Select(
            "SELECT * FROM read_record WHERE user_id=#{userId} AND platform='douban' AND external_key=#{subjectId} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ReadRecordEntity> captureLockSubjects(@Param("userId") long userId, @Param("subjectId") String subjectId);

    @Select("""
            <script>
            SELECT * FROM read_record
            WHERE user_id=#{userId} AND platform='douban' AND is_deleted=0 AND external_key IN
            <foreach collection="subjectIds" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY id FOR UPDATE
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<ReadRecordEntity> lockDoubanBooks(@Param("userId") long userId, @Param("subjectIds") List<String> subjectIds);
}
