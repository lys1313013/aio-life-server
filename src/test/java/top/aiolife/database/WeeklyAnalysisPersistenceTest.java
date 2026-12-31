package top.aiolife.database;

import com.baomidou.mybatisplus.core.toolkit.IdWorker;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.io.IOException;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import tools.jackson.databind.json.JsonMapper;
import top.aiolife.record.mapper.IExerciseRecordMapper;
import top.aiolife.record.mapper.ITimeRecordMapper;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.record.service.ITimeTrackerCategoryService;
import top.aiolife.record.service.IWereadService;
import top.aiolife.record.service.UserDictDataService;
import top.aiolife.record.service.WeeklyAnalysisJob;
import top.aiolife.record.service.WeeklyAnalysisService;
import top.aiolife.record.service.WereadStatsService;
import top.aiolife.sso.convertor.SsoApiConvertor;
import top.aiolife.sso.mapper.MessageMapper;
import top.aiolife.sso.pojo.entity.MessageEntity;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.support.IsolatedRedis;
import top.aiolife.support.PostgresFixture;
import top.aiolife.system.pojo.vo.MenuVisualVO;
import top.aiolife.system.pojo.vo.MenuVisualsVO;
import top.aiolife.system.service.MenuVisualService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.any;
import static org.mockito.Mockito.anyLong;
import static org.mockito.Mockito.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

@ActiveProfiles("test")
@SpringBootTest(
        classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
@Import(IsolatedRedis.class)
class WeeklyAnalysisPersistenceTest {
    @DynamicPropertySource
    static void isolatedDatabase(DynamicPropertyRegistry properties) throws IOException {
        PostgresFixture.register(properties);
    }

    @Autowired
    JdbcTemplate db;

    @Autowired
    MessageMapper messages;

    @Autowired
    ITimeRecordMapper times;

    @Autowired
    IExerciseRecordMapper workouts;

    @Test
    void 跨年周报按接收人去重且读取时重新检查来源权限() {
        long userId = IdWorker.getId();
        var start = LocalDate.of(2026, 12, 28);
        db.update("INSERT INTO sys_user(id, username, nickname) VALUES(?, ?, ?)", userId, "weekly" + userId, "测试");
        for (int offset : new int[] {-7, 0, 6, 7}) {
            db.update("""
                    INSERT INTO time_record(id, user_id, date, start_minute, end_minute, duration_minutes)
                    VALUES(?, ?, ?, 0, 59, 60)
                    """, IdWorker.getId(), userId, start.plusDays(offset));
        }
        for (int offset : new int[] {-1, 0, 0, 6, 7}) {
            db.update(
                    "INSERT INTO exercise_record(id, user_id, exercise_type_id, exercise_date) VALUES(?, ?, ?, ?)",
                    IdWorker.getId(),
                    userId,
                    IdWorker.getId(),
                    start.plusDays(offset));
        }

        var visuals = mock(MenuVisualService.class);
        var menus = List.of("/time/time-tracker", "/record/exercise", "/record/weread").stream()
                .map(path -> new MenuVisualVO("1", path, null, null, null))
                .toList();
        when(visuals.get(anyLong(), any())).thenReturn(new MenuVisualsVO(menus, Map.of(), null));
        var guard = new HomeSectionAccessGuard(visuals, mock(SecondaryLockGuard.class));
        var locks = mock(SecondaryLockMenuResolver.class);
        var json = JsonMapper.builderWithJackson2Defaults().build();
        var reports = new WeeklyAnalysisService(guard, locks, messages, json);
        var reading = mock(IWereadService.class);
        when(reading.statsForUser(eq(userId), eq("weekly"), anyLong())).thenAnswer(call -> {
            long epoch = call.getArgument(2);
            boolean current =
                    epoch == start.atStartOfDay(ZoneId.of("Asia/Shanghai")).toEpochSecond();
            var node = json.createObjectNode();
            node.putObject("readTimes").put(Long.toString(epoch), current ? 3600 : 1200);
            return node;
        });

        // 仅向测试账号投递。模拟两个执行器同时取到同一批账号，真实 SQL 必须去重。
        assertTrue(messages.weeklyRecipients(userId - 1, start).contains(userId));
        var delivery = mock(MessageMapper.class);
        when(delivery.weeklyRecipients(Long.MIN_VALUE, start)).thenReturn(List.of(userId));
        when(delivery.deliverWeekly(any())).thenAnswer(call -> messages.deliverWeekly(call.getArgument(0)));
        var job = new WeeklyAnalysisJob(
                reports,
                delivery,
                times,
                mock(ITimeTrackerCategoryService.class),
                workouts,
                mock(UserDictDataService.class),
                new WereadStatsService(reading, guard),
                json);
        ReflectionTestUtils.invokeMethod(job, "sendPreviousWeek", start.plusWeeks(1));
        ReflectionTestUtils.invokeMethod(job, "sendPreviousWeek", start.plusDays(9));

        var message = messages.selectOne(Wrappers.lambdaQuery(MessageEntity.class)
                .eq(MessageEntity::getReceiverId, userId)
                .eq(MessageEntity::getWeeklyStart, start));
        assertNull(message.getWeeklySnapshot());
        assertFalse(message.getContent().contains("时迹"));
        var row = SsoApiConvertor.INSTANCE.toMessageVO(message);
        reports.fillSummaries(userId, List.of(row));
        assertTrue(row.getContent().contains("时迹　未分类用时最多，共2小时，占记录时间的100%。"));
        assertTrue(row.getContent().contains("运动　2天，比上一周多1天"));
        assertTrue(row.getContent().contains("微信读书　1小时，比上一周多40分钟"));
        var report = reports.detail(userId, message.getId());
        assertEquals("2026年12月28日—2027年1月3日", report.period());
        assertEquals("↑ 1小时", report.time().metric().change());
        assertEquals("1小时", report.time().categories().getFirst().previousValue());
        assertEquals(7, report.reading().days().size());
        assertEquals(7, report.exercise().workouts().getLast().weekday());
        assertThrows(ResponseStatusException.class, () -> reports.detail(userId + 1, message.getId()));
        when(locks.findMatchedPath(userId, "/record/weread")).thenReturn("/record/weread");
        reports.fillSummaries(userId, List.of(row));
        assertFalse(row.getContent().contains("读书"));
        assertNull(reports.detail(userId, message.getId()).reading());
        messages.deleteById(message.getId());
        assertThrows(ResponseStatusException.class, () -> reports.detail(userId, message.getId()));
        assertFalse(messages.weeklyRecipients(userId - 1, start).contains(userId));
    }
}
