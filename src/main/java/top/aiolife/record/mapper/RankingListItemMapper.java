package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.Collection;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.RankingListItemEntity;
import top.aiolife.record.pojo.vo.RankingBadgeVO;
import top.aiolife.record.pojo.vo.Top250ItemVO;
import top.aiolife.record.util.DoubanCoverPath;

@Mapper
public interface RankingListItemMapper extends BaseMapper<RankingListItemEntity> {
    @Select("""
        <script>
        SELECT i.creative_work_id, l.id AS ranking_list_id, l.name, i.rank
        FROM ranking_list_item i JOIN ranking_list l ON l.id=i.ranking_list_id AND l.is_deleted=0
        JOIN creative_work w ON w.id=i.creative_work_id AND w.is_deleted=0
        WHERE i.is_deleted=0 AND i.creative_work_id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        ORDER BY l.name, l.id
        </script>
        """)
    List<RankingBadgeVO> badges(Collection<Long> ids);

    /** 榜单返回公开地址与匿名读图资格共同使用当前入榜关系和已就绪的来源对象。 */
    String TOP250_WORK_COVERS =
            """
        FROM ranking_list l
        JOIN ranking_list_item i ON i.ranking_list_id = l.id AND i.is_deleted = 0
          AND l.is_deleted = 0 AND l.publisher_code = 'douban' AND l.edition_key = 'current'
        JOIN creative_work w ON w.id = i.creative_work_id AND w.is_deleted = 0 AND w.platform = 'douban'
          AND ((l.list_key = 'movie_top250' AND w.resource_type = 'movie_subject')
            OR (l.list_key = 'book_top250' AND w.resource_type = 'book_subject'))
        CROSS JOIN LATERAL (
          SELECT substring(split_part(w.cover_url, '?', 1) FROM '(?i)^https://[a-z0-9.-]+(?::443)?(/[^#]*)$') AS path
        ) url
        CROSS JOIN LATERAL (
          SELECT regexp_match(url.path, CASE WHEN w.resource_type = 'book_subject' AND url.path LIKE '/view/subject/%'
        """ + "THEN '" + DoubanCoverPath.BOOK + "' ELSE '" + DoubanCoverPath.PHOTO + "' END) AS parts" + """
        ) cover
        LEFT JOIN external_resource src ON src.platform = w.platform AND src.state = 'READY' AND src.is_deleted = 0
          AND src.resource_type = CASE WHEN w.resource_type = 'book_subject' THEN 'book_cover' ELSE 'movie_poster' END
          AND src.variant = cover.parts[1] AND src.external_key = cover.parts[2]
        """;

    @Select("""
        <script>
        SELECT w.id::text AS work_id, i.rank, w.title, w.external_key AS subject_id,
               CASE WHEN w.cover_url IS NOT NULL THEN '/creative-works/' || w.id || '/ranking-cover' END AS cover_path,
               o.content_hash AS cover_hash, o.content_type AS cover_content_type,
               CASE WHEN done.external_key IS NULL THEN 0 ELSE 1 END AS completed, done.finish_date
        """ + TOP250_WORK_COVERS + """
        LEFT JOIN storage_object o ON o.id = src.storage_object_id AND o.is_deleted = 0
        LEFT JOIN (
          SELECT r.external_key, MAX(r.finish_date) AS finish_date
          FROM <choose><when test="media == 'book'">read_record</when><otherwise>movie</otherwise></choose> r
          WHERE r.user_id = #{owner} AND r.platform = 'douban'
            AND r.is_deleted = 0 AND r.status = 'completed'
          GROUP BY r.external_key
        ) done ON done.external_key = w.external_key
        WHERE l.id = #{listId} AND l.list_key = (#{media} || '_top250')
        ORDER BY i.rank NULLS LAST, i.sort_order, w.id
        </script>
        """)
    List<Top250ItemVO> top250(@Param("media") String media, @Param("listId") long listId, @Param("owner") long owner);
}
