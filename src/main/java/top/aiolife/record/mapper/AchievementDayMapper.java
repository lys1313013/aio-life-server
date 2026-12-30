package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.AchievementDayEntity;

@Mapper
public interface AchievementDayMapper extends BaseMapper<AchievementDayEntity> {
    @Select("""
            SELECT activity_date, activity_count FROM achievement_day
            WHERE user_id = #{userId} AND platform = #{platform} AND account_key = #{accountKey} AND is_deleted = 0
            ORDER BY activity_date
            """)
    List<AchievementDayEntity> listCounts(
            @Param("userId") long userId, @Param("platform") String platform, @Param("accountKey") String accountKey);

    default List<LocalDate> listDays(long userId, String platform, String accountKey) {
        return listCounts(userId, platform, accountKey).stream()
                .map(AchievementDayEntity::getActivityDate)
                .toList();
    }

    default int recordDays(long userId, String platform, String accountKey, List<LocalDate> days) {
        var dates = new TreeMap<LocalDate, Integer>();
        for (LocalDate day : days) {
            dates.put(day, 1);
        }
        return recordCounts(userId, platform, accountKey, dates);
    }

    /** 外部平台提供按日快照，按日期取最大已确认次数，重复同步不累加。 */
    default int recordCounts(long userId, String platform, String accountKey, Map<LocalDate, Integer> counts) {
        var batch = new ArrayList<AchievementDayEntity>();
        int total = 0;
        for (var entry : counts.entrySet()) {
            if (entry.getValue() == null || entry.getValue() <= 0) {
                continue;
            }
            var row = new AchievementDayEntity();
            row.setId(IdWorker.getId());
            row.setActivityDate(entry.getKey());
            row.setActivityCount(entry.getValue());
            batch.add(row);
            if (batch.size() == 500) {
                total += insertDays(userId, platform, accountKey, batch);
                batch.clear();
            }
        }
        if (!batch.isEmpty()) {
            total += insertDays(userId, platform, accountKey, batch);
        }
        return total;
    }

    @Insert("""
            <script>
            INSERT INTO achievement_day AS d
                (id, user_id, platform, account_key, activity_date, activity_count, create_user, update_user)
            SELECT v.id, u.id, #{platform}, #{accountKey}, v.day, v.amount, u.id, u.id
            FROM (SELECT id FROM sys_user WHERE id = #{userId}
                    AND is_deleted = 0 AND erasure_requested_at IS NULL FOR UPDATE) u
            CROSS JOIN (VALUES
                <foreach collection="rows" item="r" separator=",">
                  (#{r.id}::bigint, #{r.activityDate}::date, #{r.activityCount}::integer)
                </foreach>
            ) AS v(id, day, amount)
            ORDER BY v.day
            ON CONFLICT (user_id, platform, account_key, activity_date) DO UPDATE SET
                activity_count = EXCLUDED.activity_count, update_time = CURRENT_TIMESTAMP, update_user = EXCLUDED.user_id
            WHERE d.is_deleted = 0 AND d.activity_count &lt; EXCLUDED.activity_count
            </script>
            """)
    int insertDays(
            @Param("userId") long userId,
            @Param("platform") String platform,
            @Param("accountKey") String accountKey,
            @Param("rows") List<AchievementDayEntity> rows);
}
