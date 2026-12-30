package top.aiolife.record.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface MovieCoverBackfillMapper {
    String NO_PERSONAL_COVER = """
        NOT EXISTS (SELECT 1 FROM attachment a WHERE a.biz_type='movie_cover'
            AND a.biz_id=m.id AND a.is_deleted=0)
        """;

    record Candidate(long id, String externalKey) {}

    record Claim(long id, long userId, String url, int attempts, LocalDateTime leaseUntil) {}

    @Select("""
        <script>
        SELECT m.id, m.external_key FROM movie m
        WHERE m.user_id=#{userId} AND m.is_deleted=0 AND m.platform='douban'
          AND m.cover_backfill_at IS NULL AND m.id &gt; #{afterId} AND
        """ + NO_PERSONAL_COVER + """
        <if test="subjects != null"> AND m.external_key IN
          <foreach collection="subjects" item="key" open="(" separator="," close=")">#{key}</foreach>
        </if>
        ORDER BY m.id LIMIT 200
        </script>
        """)
    List<Candidate> candidates(long userId, long afterId, List<String> subjects);

    @Update("""
        <script>
        UPDATE movie m SET cover_backfill_at=CURRENT_TIMESTAMP, cover_backfill_attempts=0
        WHERE m.user_id=#{userId} AND m.is_deleted=0 AND m.platform='douban'
          AND m.cover_backfill_at IS NULL AND
        """ + NO_PERSONAL_COVER + """
          AND m.id IN
          <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    int enqueue(long userId, List<Long> ids);

    // 原子领取并提交短租约，远端请求不持有个人记录的行锁。
    @Select(value = """
        WITH due AS (SELECT id FROM movie WHERE is_deleted=0 AND cover_backfill_at<=CURRENT_TIMESTAMP
            ORDER BY cover_backfill_at,id LIMIT 1 FOR UPDATE SKIP LOCKED)
        UPDATE movie m SET cover_backfill_at=clock_timestamp()+INTERVAL '3 minutes'
        FROM due WHERE m.id=due.id
        RETURNING m.id, m.user_id, m.url, m.cover_backfill_attempts AS attempts, m.cover_backfill_at AS lease_until
        """, affectData = true)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Claim claim();

    @Select("""
        SELECT CASE WHEN EXISTS (SELECT 1 FROM movie m WHERE m.id=#{id} AND m.is_deleted=0
            AND m.platform='douban' AND m.url=#{url} AND m.cover_backfill_at=#{leaseUntil} AND
        """ + NO_PERSONAL_COVER + ") THEN 1 ELSE 0 END")
    boolean needsCover(Claim claim);

    @Update("""
        UPDATE movie SET cover_backfill_at=CURRENT_TIMESTAMP + (CAST(#{retryMinutes} AS integer) * INTERVAL '1 minute'),
            cover_backfill_attempts=#{attempts}
        WHERE id=#{id} AND cover_backfill_at=#{leaseUntil}
        """)
    int finish(long id, LocalDateTime leaseUntil, Integer retryMinutes, int attempts);
}
