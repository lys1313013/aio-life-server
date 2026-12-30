package top.aiolife.database;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.extension.spring.MybatisSqlSessionFactoryBean;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mybatis.spring.SqlSessionTemplate;
import top.aiolife.record.mapper.AchievementDayMapper;
import top.aiolife.record.mapper.UserAchievementMapper;
import top.aiolife.record.pojo.entity.AchievementDayEntity;
import top.aiolife.record.pojo.entity.UserAchievementEntity;
import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class AchievementPersistenceTest extends AttachmentDatabaseFixture {
    private final LocalDateTime now = LocalDateTime.of(2026, 12, 20, 9, 30);
    private UserAchievementMapper awards;
    private AchievementDayMapper days;

    @BeforeEach
    void prepare() throws Exception {
        jdbc.execute("TRUNCATE user_achievement, achievement_day");
        jdbc.update("""
                INSERT INTO sys_user(id,username,nickname,is_deleted)
                VALUES (1,'alice','甲',0), (2,'bob','乙',0), (3,'closed','停用',1)
                """);
        var config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addMapper(UserAchievementMapper.class);
        config.addMapper(AchievementDayMapper.class);
        var factory = new MybatisSqlSessionFactoryBean();
        factory.setConfiguration(config);
        factory.setDataSource(manager.getDataSource());
        var template = new SqlSessionTemplate(factory.getObject());
        awards = template.getMapper(UserAchievementMapper.class);
        days = template.getMapper(AchievementDayMapper.class);
    }

    @Test
    void upsertBatch_允许补正达成日并保留已读与授予快照() {
        var row = progress(1L, "01", 1);
        row.setUnlockedAt(now);
        assertEquals(2, awards.upsertBatch(List.of(row, progress(1L, "10", 0))));
        assertEquals(0, awards.markSeen(2L, List.of("01"), now));
        assertEquals(1, awards.markSeen(1L, List.of("01", "10"), now));
        assertEquals(0, awards.markSeen(1L, List.of("01"), now.plusSeconds(1)));
        var correction = progress(1L, "01", 9);
        correction.setReachedOn(now.toLocalDate().minusMonths(1));
        correction.setCheckedAt(now.plusSeconds(1));
        correction.setUnlockedAt(now.plusSeconds(1));
        assertEquals(1, awards.upsertBatch(List.of(correction)));
        var next = progress(1L, "01", 0);
        next.setCheckedAt(now.plusSeconds(2));
        assertEquals(1, awards.upsertBatch(List.of(next)));
        var saved = awards.findByUser(1L);
        assertEquals(2, saved.size());
        var acquired = saved.stream()
                .filter(a -> "01".equals(a.getBadgeCode()))
                .findFirst()
                .orElseThrow();
        assertEquals(1, acquired.getProgress());
        assertEquals(now, acquired.getSeenAt());
        assertEquals(now, acquired.getUnlockedAt());
        assertEquals(correction.getReachedOn(), acquired.getReachedOn());
        assertNull(acquired.getAccountKey());
        assertEquals(0, awards.upsertBatch(List.of(correction)));
    }

    @Test
    void upsertBatch_不同账号进度隔离且注销后跳过写入() {
        assertEquals(List.of(1L, 2L), awards.scanUserIds(0L, 100));
        var first = progress(1L, "99", 6);
        first.setAccountKey("a");
        assertEquals(1, awards.upsertBatch(List.of(first)));
        var next = progress(1L, "99", 1);
        next.setCheckedAt(now.plusSeconds(1));
        next.setAccountKey("b");
        next.setTrackingSince(now.toLocalDate());
        assertEquals(1, awards.upsertBatch(List.of(next)));
        var saved = awards.findByUser(1L).getFirst();
        assertEquals("b", saved.getAccountKey());
        assertEquals(1, saved.getProgress());
        assertEquals(now.toLocalDate(), saved.getTrackingSince());
        assertEquals(0, awards.upsertBatch(List.of(progress(3L, "01", 0))));
    }

    @Test
    void recordDays_同账号按日去重计数且不同账号与平台之间隔离() {
        LocalDate today = now.toLocalDate();
        var yesterday = today.minusDays(1);
        assertEquals(2, days.recordDays(1, "github_commit", "a", List.of(today, yesterday, today)));
        assertEquals(1, days.recordCounts(1, "github_commit", "a", Map.of(today, 4, yesterday, 0)));
        assertEquals(0, days.recordCounts(1, "github_commit", "a", Map.of(today, 3)));
        assertEquals(1, days.recordDays(1, "github_commit", "b", List.of(today)));
        assertEquals(1, days.recordDays(1, "github_contribution", "a", List.of(today)));
        assertEquals(0, days.recordDays(3, "github_commit", "a", List.of(today)));
        assertEquals(List.of(yesterday, today), days.listDays(1, "github_commit", "a"));
        assertEquals(
                List.of(1, 4),
                days.listCounts(1, "github_commit", "a").stream()
                        .map(AchievementDayEntity::getActivityCount)
                        .toList());
        assertEquals(List.of(), days.listDays(2, "github_commit", "a"));
    }

    private UserAchievementEntity progress(long userId, String badgeCode, int progress) {
        var row = new UserAchievementEntity();
        row.setId(IdWorker.getId());
        row.setUserId(userId);
        row.setBadgeCode(badgeCode);
        row.setProgress(progress);
        row.setCheckedAt(now);
        return row;
    }
}
