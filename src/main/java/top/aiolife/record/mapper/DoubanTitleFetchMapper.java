package top.aiolife.record.mapper;

import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.SelectProvider;
import org.apache.ibatis.annotations.UpdateProvider;
import top.aiolife.record.util.DoubanSubjectUrl.MediaType;

@Mapper
public interface DoubanTitleFetchMapper {
    record Claim(long id, String externalKey, String title, int attempts, LocalDateTime leaseUntil) {}

    @UpdateProvider(type = Statements.class, method = "enqueue")
    void enqueue(@Param("media") MediaType media, @Param("ids") List<Long> ids);

    @SelectProvider(type = Statements.class, method = "claim", affectData = true)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Claim claim(@Param("media") MediaType media);

    @UpdateProvider(type = Statements.class, method = "finish")
    int finish(@Param("media") MediaType media, @Param("job") Claim job,
               @Param("resultTitle") String resultTitle, @Param("retryMinutes") Integer retryMinutes,
               @Param("attempts") int attempts);

    @UpdateProvider(type = Statements.class, method = "clear")
    void clear(@Param("media") MediaType media, @Param("job") Claim job);

    class Statements {
        // 表名只从内部枚举选择，条目、标题、租约和重试参数均绑定。
        private static String table(MediaType media) {
            return switch (media) {
                case MOVIE -> "movie";
                case BOOK -> "read_record";
            };
        }

        public static String enqueue(@Param("media") MediaType media) {
            return """
                <script>
                UPDATE %s SET douban_title_fetch_at = CURRENT_TIMESTAMP, douban_title_fetch_attempts = 0
                WHERE id IN
                <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
                </script>
                """.formatted(table(media));
        }

        public static String claim(@Param("media") MediaType media) {
            return """
                WITH due AS (
                    SELECT id FROM %1$s
                    WHERE is_deleted = 0 AND platform = 'douban'
                      AND douban_title_fetch_at <= CURRENT_TIMESTAMP
                    ORDER BY douban_title_fetch_at, id LIMIT 1 FOR UPDATE SKIP LOCKED
                )
                UPDATE %1$s r SET douban_title_fetch_at = clock_timestamp() + INTERVAL '3 minutes'
                FROM due WHERE r.id = due.id
                RETURNING r.id, r.external_key, r.title, r.douban_title_fetch_attempts AS attempts,
                    r.douban_title_fetch_at AS lease_until
                """.formatted(table(media));
        }

        public static String finish(@Param("media") MediaType media) {
            return """
                UPDATE %s SET title = COALESCE(#{resultTitle}, title),
                    update_time = CASE WHEN CAST(#{resultTitle} AS varchar) IS NULL
                        THEN update_time ELSE CURRENT_TIMESTAMP END,
                    douban_title_fetch_at = CURRENT_TIMESTAMP + (CAST(#{retryMinutes} AS integer) * INTERVAL '1 minute'),
                    douban_title_fetch_attempts = #{attempts}
                WHERE id = #{job.id} AND is_deleted = 0 AND platform = 'douban'
                  AND external_key = #{job.externalKey} AND title = #{job.title}
                  AND douban_title_fetch_at = #{job.leaseUntil}
                """.formatted(table(media));
        }

        public static String clear(@Param("media") MediaType media) {
            return """
                UPDATE %s SET douban_title_fetch_at = NULL, douban_title_fetch_attempts = 0
                WHERE id = #{job.id} AND douban_title_fetch_at = #{job.leaseUntil}
                """.formatted(table(media));
        }
    }
}
