package top.aiolife.scheduling;

import top.aiolife.record.service.WeeklyAnalysisJob;
import top.aiolife.record.service.achievement.AchievementJob;

import static top.aiolife.support.MockMatchers.anyWrapper;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.metadata.TableInfoHelper;
import org.apache.ibatis.builder.MapperBuilderAssistant;
import java.time.Instant;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.util.ReflectionTestUtils;
import top.aiolife.core.lock.DistributedLockExecutor;
import top.aiolife.record.notification.HomeCardReminderJob;
import top.aiolife.scheduling.mapper.ScheduledJobMapper;
import top.aiolife.scheduling.mapper.ScheduledJobLogMapper;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;
import top.aiolife.scheduling.pojo.entity.ScheduledJobLogEntity;
import top.aiolife.scheduling.pojo.req.ScheduledJobUpdateReq;
import top.aiolife.scheduling.service.*;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;

class ScheduledJobTest {
    ScheduledJobMapper jobs = mock(ScheduledJobMapper.class);
    ScheduledJobLogMapper logs = mock(ScheduledJobLogMapper.class);
    HomeCardReminderJob reminders = mock(HomeCardReminderJob.class);
    WeeklyAnalysisJob weekly = mock(WeeklyAnalysisJob.class);
    AchievementJob achievements = mock(AchievementJob.class);
    ScheduledJobRegistry registry = new ScheduledJobRegistry(achievements, reminders, weekly);
    ApplicationEventPublisher events = mock(ApplicationEventPublisher.class);
    MockEnvironment environment = new MockEnvironment();
    ScheduledJobService service = new ScheduledJobService(jobs, logs, registry, events, environment);
    DistributedLockExecutor locks = mock(DistributedLockExecutor.class);
    ScheduledJobEntity row;

    @BeforeEach void init() {
        var assistant = new MapperBuilderAssistant(new MybatisConfiguration(), "test");
        TableInfoHelper.initTableInfo(assistant, ScheduledJobEntity.class);
        TableInfoHelper.initTableInfo(assistant, ScheduledJobLogEntity.class);
        row = new ScheduledJobEntity(); row.setId(9007199254740993L); row.setJobCode(ScheduledJobRegistry.HOME_REMINDER);
        row.setCron("0 30 23 * * ?"); row.setIsEnabled(1); row.setRevision(0);
        when(jobs.selectById(row.getId())).thenReturn(row);
        ReflectionTestUtils.setField(service, "schedulerEnabled", true);
    }

    @Test void Cron校验拒绝秒级频率非法日期与无未来时间() {
        assertEquals("0 30 23 * * ?", ScheduledJobRules.validateCron(" 0  30 23 * * ? "));
        assertThrows(IllegalArgumentException.class, () -> ScheduledJobRules.validateCron("* * * * * *"));
        assertThrows(IllegalArgumentException.class, () -> ScheduledJobRules.validateCron("0 0 25 * * ?"));
        assertThrows(IllegalArgumentException.class, () -> ScheduledJobRules.validateCron("0 0 0 31 2 ?"));
        assertThrows(IllegalArgumentException.class, () -> ScheduledJobRules.validateCron("-"));
        assertThrows(IllegalArgumentException.class, () -> ScheduledJobRules.validateCron("@daily"));
    }

    @Test void 保存并发冲突不得发布调度事件() {
        var req = new ScheduledJobUpdateReq(); req.setCron(row.getCron()); req.setIsEnabled(0); req.setRevision(0);
        when(jobs.update(isNull(), anyWrapper())).thenReturn(0);
        assertThrows(IllegalArgumentException.class, () -> service.update(row.getId(), req, 1L));
        verifyNoInteractions(events);
        when(jobs.update(isNull(), anyWrapper())).thenReturn(1);
        service.update(row.getId(), req, 1L);
        verify(events).publishEvent(new ScheduledJobChanged(row.getId()));
    }

    @Test void 初始化使用提醒Cron并且不覆盖已有配置() {
        environment.setProperty("aio.life.server.home-card-reminder-cron", "0 0 22 * * ?");
        when(jobs.selectCount(any())).thenReturn(0L);
        service.initializeDefaults();
        verify(jobs).insertIfAbsent(argThat((ScheduledJobEntity j) -> j.getJobCode().equals(ScheduledJobRegistry.WEEKLY)
                && j.getCron().equals("0 0 8 ? * MON") && j.getIsEnabled() == 1));
        verify(jobs).insertIfAbsent(argThat((ScheduledJobEntity j) -> j.getJobCode().equals(ScheduledJobRegistry.ACHIEVEMENTS)
                && j.getCron().equals("0 45 23 * * ?") && j.getIsEnabled() == 1));
        registry.execute(ScheduledJobRegistry.ACHIEVEMENTS);
        verify(achievements).refreshAll();
        registry.execute(ScheduledJobRegistry.WEEKLY);
        verify(weekly).sendPreviousWeek();
        verify(jobs).insertIfAbsent(argThat((ScheduledJobEntity j) -> j.getJobCode().equals(ScheduledJobRegistry.HOME_REMINDER) && j.getCron().equals("0 0 22 * * ?")));
        clearInvocations(jobs);
        when(jobs.selectCount(any())).thenReturn(1L);
        service.initializeDefaults();
        verify(jobs, never()).insertIfAbsent(any(ScheduledJobEntity.class));
    }

    private ScheduledJobExecutionService execution() {
        when(locks.tryRun(anyString(), any())).thenAnswer(call -> { call.getArgument(1, Runnable.class).run(); return true; });
        when(logs.insertIfAbsent(any(ScheduledJobLogEntity.class))).thenAnswer(call -> { call.getArgument(0, ScheduledJobLogEntity.class).setId(99L); return 1; });
        return new ScheduledJobExecutionService(service, logs, registry, locks);
    }

    @Test void 自检批量查日志且无候选时不访问执行锁() {
        var execution = new ScheduledJobExecutionService(service, logs, registry, locks);
        execution.recover(List.of());
        execution.recover(List.of(row.getId(), 2L));
        verify(logs).selectList(anyWrapper());
        verifyNoMoreInteractions(logs);
        verifyNoInteractions(locks);
    }

    @Test void 自检遇到运行中或锁状态未知时保留日志() {
        var execution = new ScheduledJobExecutionService(service, logs, registry, locks);
        var active = new ScheduledJobLogEntity(); active.setJobId(row.getId()); active.setId(1L);
        var unknown = new ScheduledJobLogEntity(); unknown.setJobId(2L); unknown.setId(2L);
        when(logs.selectList(anyWrapper())).thenReturn(List.of(active, unknown));
        when(locks.isLocked("scheduled-job:execution:" + row.getId())).thenReturn(true);
        when(locks.isLocked("scheduled-job:execution:2")).thenThrow(new IllegalStateException("Redis unavailable"));
        execution.recover(List.of(row.getId(), 2L));
        verify(logs).selectList(anyWrapper());
        verifyNoMoreInteractions(logs);
        verify(locks).isLocked("scheduled-job:execution:" + row.getId());
        verify(locks).isLocked("scheduled-job:execution:2");
        verifyNoMoreInteractions(locks);
    }

    @Test void 遗留日志自检与计划触发交错时仅业务获取执行锁() {
        var execution = execution();
        var orphan = new ScheduledJobLogEntity(); orphan.setJobId(row.getId()); orphan.setId(1L);
        when(logs.selectList(anyWrapper())).thenReturn(List.of(orphan));
        String key = "scheduled-job:execution:" + row.getId();
        when(locks.isLocked(key)).thenAnswer(call -> {
            execution.execute(row, Instant.parse("2026-10-25T15:30:00Z"), null);
            return false;
        });
        execution.recover(List.of(row.getId()));
        verify(locks).isLocked(key);
        verify(locks).tryRun(eq(key), any());
        verify(reminders).sendToday();
        verify(logs, never()).insert(any(ScheduledJobLogEntity.class));
    }

    @Test void 同一计划时点重复触发只执行一次() {
        var execution = execution();
        var count = new AtomicInteger();
        when(logs.insertIfAbsent(any(ScheduledJobLogEntity.class))).thenAnswer(call -> {
            if (count.incrementAndGet() > 1) return 0;
            call.getArgument(0, ScheduledJobLogEntity.class).setId(99L); return 1;
        });
        Instant scheduled = Instant.parse("2026-10-25T15:30:00Z");
        execution.execute(row, scheduled, null);
        execution.execute(row, scheduled, null);
        verify(reminders, times(1)).sendToday();
        verify(logs, times(2)).insertIfAbsent(argThat((ScheduledJobLogEntity e) -> e.getTriggerKey().equals("AUTO:" + scheduled.toEpochMilli())));
    }

    @Test void 暂停和旧配置回调不执行但暂停任务仍可手动执行() {
        var execution = execution();
        var old = new ScheduledJobEntity(); old.setId(row.getId()); old.setRevision(0);
        row.setRevision(1);
        execution.execute(old, Instant.now(), null);
        row.setIsEnabled(0);
        execution.execute(row, Instant.now(), null);
        verifyNoInteractions(reminders);
        execution.execute(row, null, 1L);
        verify(reminders).sendToday();
    }

    @Test void 互斥失败只记跳过且业务异常记失败不泄露错误内容() {
        var execution = execution();
        doReturn(false).when(locks).tryRun(anyString(), any());
        execution.execute(row, null, 1L);
        verifyNoInteractions(reminders);
        verify(logs).insert(argThat((ScheduledJobLogEntity e) -> "SKIPPED".equals(e.getStatus())));
        when(locks.tryRun(anyString(), any())).thenAnswer(call -> { call.getArgument(1, Runnable.class).run(); return true; });
        doThrow(new IllegalStateException("external-secret-response")).when(reminders).sendToday();
        execution.execute(row, null, 1L);
        verify(logs, atLeastOnce()).update(isNull(), argThat((Wrapper<ScheduledJobLogEntity> w) ->
                w instanceof com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper<?> update
                && update.getParamNameValuePairs().containsValue("FAILED")
                && update.getParamNameValuePairs().values().stream().noneMatch(v -> v.toString().contains("external-secret-response"))));
    }

    @Test void 调度刷新复用未修改配置并在暂停后移除旧触发器() {
        var execution = mock(ScheduledJobExecutionService.class);
        var runtime = new ScheduledJobRuntime(jobs, service, execution, registry);
        ReflectionTestUtils.setField(runtime, "enabled", true);
        when(jobs.selectCount(any())).thenReturn(1L);
        when(jobs.selectList(any())).thenReturn(List.of(row));
        runtime.initialize();
        try {
            runtime.start();
            var registrations = (Map<?, ?>) ReflectionTestUtils.getField(runtime, "registrations");
            assertEquals(1, registrations.size());
            Object first = registrations.get(row.getId());
            verify(execution).recover(List.of(row.getId()));
            runtime.changed(new ScheduledJobChanged(row.getId()));
            verify(execution).recover(List.of(row.getId()));
            runtime.refresh(); assertSame(first, registrations.get(row.getId()));
            verify(execution, times(2)).recover(List.of(row.getId()));
            row.setRevision(1); row.setCron("0 0 7 * * ?");
            runtime.refresh(); assertNotSame(first, registrations.get(row.getId()));
            row.setIsEnabled(0); runtime.refresh(); assertTrue(registrations.isEmpty());
        } finally { runtime.close(); }
    }

    @Test void 真实Cron触发器将计划时间交给统一执行入口() {
        var execution = mock(ScheduledJobExecutionService.class);
        var runtime = new ScheduledJobRuntime(jobs, service, execution, registry);
        ReflectionTestUtils.setField(runtime, "enabled", true);
        var next = ZonedDateTime.now(ScheduledJobRules.ZONE).plusSeconds(3).withNano(0);
        row.setCron(next.getSecond() + " " + next.getMinute() + " " + next.getHour() + " "
                + next.getDayOfMonth() + " " + next.getMonthValue() + " ?");
        when(jobs.selectCount(any())).thenReturn(1L);
        when(jobs.selectList(any())).thenReturn(List.of(row));
        runtime.initialize();
        try {
            runtime.start();
            verify(execution, timeout(6000)).execute(eq(row), eq(next.toInstant()), isNull());
        } finally { runtime.close(); }
    }

    @Test void 异步基础设施失败会写入可见执行日志() {
        var execution = mock(ScheduledJobExecutionService.class);
        var runtime = new ScheduledJobRuntime(jobs, service, execution, registry);
        ReflectionTestUtils.setField(runtime, "enabled", true);
        when(jobs.selectCount(any())).thenReturn(1L);
        when(jobs.selectList(any())).thenReturn(List.of(row));
        doThrow(new IllegalStateException("Redis unavailable")).when(execution).execute(row, null, 1L);
        runtime.initialize();
        try {
            runtime.start(); runtime.runNow(row.getId(), 1L);
            verify(execution, timeout(2000)).infrastructureFailed(row, null, 1L);
        } finally { runtime.close(); }
    }

    @Test void 总开关关闭时拒绝手动执行且不注册自动任务() {
        var runtime = new ScheduledJobRuntime(jobs, service, mock(ScheduledJobExecutionService.class), registry);
        when(jobs.selectCount(any())).thenReturn(1L);
        runtime.initialize();
        try {
            runtime.start();
            assertThrows(IllegalArgumentException.class, () -> runtime.runNow(row.getId(), 1L));
            assertTrue(((Map<?, ?>) ReflectionTestUtils.getField(runtime, "registrations")).isEmpty());
        } finally { runtime.close(); }
    }
}
