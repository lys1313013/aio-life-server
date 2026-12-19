package top.aiolife.database;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import java.time.Instant;
import java.time.LocalDateTime;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.notification.HomeCardReminderJob;
import top.aiolife.record.service.WeeklyAnalysisJob;
import top.aiolife.record.service.achievement.AchievementJob;
import top.aiolife.scheduling.mapper.ScheduledJobMapper;
import top.aiolife.scheduling.mapper.ScheduledJobLogMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.scheduling.pojo.entity.ScheduledJobLogEntity;
import top.aiolife.scheduling.pojo.req.ScheduledJobUpdateReq;
import top.aiolife.scheduling.service.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

/** 真实PostgreSQL验证乐观更新、唯一触发键、执行日志和分页；业务调用模拟，不发通知。 */
@ActiveProfiles("test")
@SpringBootTest(classes = PhysicalTableEntitySelectIntegrationTest.DatabaseMapperTestApplication.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE)
@Transactional
class ScheduledJobPersistenceTest {
    @Autowired ScheduledJobMapper jobs;
    @Autowired ScheduledJobLogMapper logs;

    @Test void 配置保存日志分页和重复触发在真实PostgreSQL上闭环() {
        var reminders = mock(HomeCardReminderJob.class);
        var registry = new ScheduledJobRegistry(mock(AchievementJob.class), reminders, mock(WeeklyAnalysisJob.class));
        var service = new ScheduledJobService(jobs, logs, registry, mock(ApplicationEventPublisher.class), new MockEnvironment());
        service.initializeDefaults(); service.initializeDefaults();
        assertEquals(3, service.list().size());
        var row = jobs.selectOne(new LambdaQueryWrapper<ScheduledJobEntity>().eq(ScheduledJobEntity::getJobCode, ScheduledJobRegistry.HOME_REMINDER));
        var req = new ScheduledJobUpdateReq(); req.setCron("0 0 22 * * ?"); req.setIsEnabled(0); req.setRevision(0);
        var saved = service.update(row.getId(), req, 1L);
        assertEquals(0, saved.getIsEnabled()); assertEquals(1, saved.getRevision());
        final Long jobId = row.getId();
        assertThrows(IllegalArgumentException.class, () -> service.update(jobId, req, 1L));
        service.initializeDefaults(); assertEquals(0, service.require(row.getId()).getIsEnabled());
        req.setRevision(1); req.setIsEnabled(1); service.update(row.getId(), req, 1L);
        row = service.require(row.getId());
        var locks = mock(DistributedLockExecutor.class);
        when(locks.tryRun(anyString(), any())).thenAnswer(call -> { call.getArgument(1, Runnable.class).run(); return true; });
        var execution = new ScheduledJobExecutionService(service, logs, registry, locks);
        Instant scheduled = Instant.parse("2026-10-25T14:00:00Z");
        execution.execute(row, scheduled, null); execution.execute(row, scheduled, null);
        verify(reminders, times(1)).sendToday();
        var first = service.logs(row.getId(), 1, 1);
        assertEquals(1L, first.getTotal()); assertEquals("SUCCESS", first.getItems().getFirst().getStatus());
        assertNotNull(first.getItems().getFirst().getDurationMs());
        doThrow(new IllegalStateException("private response")).when(reminders).sendToday();
        execution.execute(row, null, 1L);
        var second = service.logs(row.getId(), 1, 1);
        assertEquals(2L, second.getTotal()); assertEquals("FAILED", second.getItems().getFirst().getStatus());
        assertEquals(1L, second.getItems().getFirst().getCreateUser());
        assertFalse(second.getItems().getFirst().getMessage().contains("private response"));
        assertEquals("SUCCESS", service.logs(row.getId(), 2, 1).getItems().getFirst().getStatus());
        var orphan = running(jobId, "orphan");
        var finishing = running(jobId, "finishing");
        var fresh = running(jobId, "fresh");
        logs.insert(orphan);
        logs.insert(finishing);
        when(locks.isLocked("scheduled-job:execution:" + jobId)).thenAnswer(call -> {
            // 模拟自检已取快照，旧业务刚完成，随后另一实例启动新一轮。
            finishing.setStatus("SUCCESS");
            logs.updateById(finishing);
            logs.insert(fresh);
            return false;
        });
        execution.recover(List.of(jobId));
        assertEquals("INTERRUPTED", logs.selectById(orphan.getId()).getStatus());
        assertNull(logs.selectById(orphan.getId()).getDurationMs());
        assertEquals("SUCCESS", logs.selectById(finishing.getId()).getStatus());
        assertEquals("RUNNING", logs.selectById(fresh.getId()).getStatus());
        final Long id = row.getId();
        assertThrows(IllegalArgumentException.class, () -> service.logs(id, 0, 20));
        assertThrows(IllegalArgumentException.class, () -> service.logs(id, 1, 201));
    }

    private ScheduledJobLogEntity running(Long jobId, String triggerKey) {
        var entry = new ScheduledJobLogEntity();
        entry.fillCreateCommonField(null);
        entry.setJobId(jobId); entry.setTriggerKey(triggerKey); entry.setTriggerType("AUTO");
        entry.setStatus("RUNNING"); entry.setStartTime(LocalDateTime.now()); entry.setInstanceId("instance");
        return entry;
    }
}
