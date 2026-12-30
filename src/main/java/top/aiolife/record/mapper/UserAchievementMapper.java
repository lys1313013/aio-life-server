package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.UserAchievementEntity;

@Mapper
public interface UserAchievementMapper extends BaseMapper<UserAchievementEntity> {
    @Select("""
            SELECT id, user_id, badge_code, account_key, progress, checked_at, tracking_since, reached_on, unlocked_at, seen_at, is_worn
            FROM user_achievement WHERE user_id = #{userId} AND is_deleted = 0
            """)
    List<UserAchievementEntity> findByUser(@Param("userId") long userId);

    /** 与进度回算保持相同的加锁顺序，串行化同一账号在不同设备上的选择。 */
    @Select("""
            SELECT u.id FROM sys_user u
            JOIN user_achievement a ON a.user_id = u.id AND a.badge_code = #{code}
            WHERE u.id = #{userId} AND u.is_deleted = 0 AND u.erasure_requested_at IS NULL
                AND a.is_deleted = 0 AND a.unlocked_at IS NOT NULL
            FOR UPDATE OF u
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockWearOwner(@Param("userId") long userId, @Param("code") String code);

    @Select("""
            SELECT badge_code FROM user_achievement
            WHERE user_id = #{userId} AND is_deleted = 0 AND is_worn = 1
            """)
    String wornCode(@Param("userId") long userId);

    @Update("""
            UPDATE user_achievement SET is_worn = #{state}, update_user = #{userId}, update_time = CURRENT_TIMESTAMP
            WHERE user_id = #{userId} AND badge_code = #{code} AND is_deleted = 0 AND unlocked_at IS NOT NULL
            """)
    int setWorn(@Param("userId") long userId, @Param("code") String code, @Param("state") int state);

    @Select("""
            SELECT id FROM sys_user WHERE id > #{afterId} AND is_deleted = 0 AND erasure_requested_at IS NULL
            ORDER BY id LIMIT #{limit}
            """)
    List<Long> scanUserIds(@Param("afterId") long afterId, @Param("limit") int limit);

    /**
     * 只锁定仍有效的所属账号，避免后台刷新在注销清理后写回。
     * 未解锁时进度可回退。解锁后保留授予快照和已读状态，同账号补录可更正更早的达成日。
     */
    @Insert("""
            <script>
            INSERT INTO user_achievement AS a
                (id, user_id, badge_code, account_key, progress, checked_at, tracking_since, reached_on, unlocked_at, create_user, update_user)
            SELECT v.id, u.id, v.code, v.account_key, v.progress, v.checked_at, v.tracking_since, v.reached_on, v.unlocked_at, u.id, u.id
            FROM (SELECT id FROM sys_user WHERE id = #{rows[0].userId}
                    AND is_deleted = 0 AND erasure_requested_at IS NULL FOR UPDATE) u
            JOIN (VALUES
                <foreach collection="rows" item="r" separator=",">
                  (#{r.id}::bigint, #{r.userId}::bigint, #{r.badgeCode}::text, #{r.accountKey}::text,
                   #{r.progress}::integer, #{r.checkedAt}::timestamp, #{r.trackingSince}::date,
                   #{r.reachedOn}::date, #{r.unlockedAt}::timestamp)
                </foreach>
            ) AS v(id, user_id, code, account_key, progress, checked_at, tracking_since, reached_on, unlocked_at) ON u.id = v.user_id
            ORDER BY v.code
            ON CONFLICT (user_id, badge_code) DO UPDATE SET
                account_key = CASE WHEN a.unlocked_at IS NULL THEN EXCLUDED.account_key ELSE a.account_key END,
                tracking_since = CASE WHEN a.unlocked_at IS NULL THEN EXCLUDED.tracking_since ELSE a.tracking_since END,
                progress = CASE WHEN a.unlocked_at IS NULL THEN EXCLUDED.progress ELSE a.progress END,
                reached_on = CASE WHEN a.unlocked_at IS NULL THEN EXCLUDED.reached_on
                    WHEN a.account_key IS NOT DISTINCT FROM EXCLUDED.account_key THEN LEAST(a.reached_on, EXCLUDED.reached_on)
                    ELSE a.reached_on END,
                unlocked_at = COALESCE(a.unlocked_at, EXCLUDED.unlocked_at),
                checked_at = EXCLUDED.checked_at, update_time = CURRENT_TIMESTAMP, update_user = EXCLUDED.user_id
            WHERE a.is_deleted = 0 AND a.checked_at &lt;= EXCLUDED.checked_at
            </script>
            """)
    int upsertBatch(@Param("rows") List<UserAchievementEntity> rows);

    @Update("""
            <script>
            UPDATE user_achievement SET seen_at = #{now}, update_user = #{userId}, update_time = #{now}
            WHERE user_id = #{userId} AND is_deleted = 0 AND unlocked_at IS NOT NULL AND seen_at IS NULL
                AND badge_code IN
                <foreach collection="codes" item="code" open="(" separator="," close=")">#{code}</foreach>
            </script>
            """)
    int markSeen(
            @Param("userId") long userId, @Param("codes") List<String> badgeCodes, @Param("now") LocalDateTime now);
}
