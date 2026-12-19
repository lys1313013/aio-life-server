package top.aiolife.record.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.aiolife.record.provider.DashboardCardProvider;
import top.aiolife.record.service.DashboardService;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.scheduling.service.ScheduledJobRules;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.sso.pojo.entity.UserEntity;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.system.mapper.HomeCardPreferenceMapper;
import top.aiolife.system.service.HomeCardPreferenceService;
import top.aiolife.system.service.HomeCardPreferenceService.Overview;

class HomeCardReminderTest {
    private final DashboardService dashboard = mock(DashboardService.class);
    private final HomeCardPreferenceService preferences = mock(HomeCardPreferenceService.class);
    private final HomeSectionAccessGuard access = mock(HomeSectionAccessGuard.class);
    private final SecondaryLockMenuResolver locks = mock(SecondaryLockMenuResolver.class);
    private final HomeCardReminderService service = new HomeCardReminderService(dashboard, preferences, access, locks);
    private final HomeCardPreferenceMapper mapper = mock(HomeCardPreferenceMapper.class);
    private final UserMapper users = mock(UserMapper.class);
    private final AbstractNotificationSender email = mock(AbstractNotificationSender.class);
    private final AbstractNotificationSender station = mock(AbstractNotificationSender.class);
    private final NotificationDispatcher dispatcher = mock(NotificationDispatcher.class);
    private final NotificationSendGuard guard = mock(NotificationSendGuard.class);
    private final HomeCardReminderJob job = new HomeCardReminderJob(mapper, users, service,
            List.of(email, station), dispatcher, guard);
    private final UserEntity user = new UserEntity();

    private DashboardCardProvider provider(String type) {
        var provider = mock(DashboardCardProvider.class);
        when(dashboard.provider(type)).thenReturn(provider);
        when(provider.isVisible(7L)).thenReturn(true);
        when(provider.isPendingToday(7L)).thenReturn(true);
        return provider;
    }

    @BeforeEach
    void setup() {
        user.setId(7L);
        when(users.selectById(7L)).thenReturn(user);
        when(mapper.reminderRecipients(Long.MIN_VALUE)).thenReturn(List.of(7L));
        when(access.accessibleMenus(7L)).thenReturn(Set.of("/record/exercise", "/record/weread"));
        when(preferences.enabledOverview(7L)).thenReturn(List.of(
                new Overview("overview.exercise", "今日运动", 0, true),
                new Overview("overview.read", "今日阅读", 1, false),
                new Overview("overview.duolingo", "多邻国", 2, true),
                new Overview("overview.github", "GitHub", 3, true),
                new Overview("overview.new", "新概览", 4, true)));
        when(email.getChannel()).thenReturn("EMAIL");
        when(station.getChannel()).thenReturn("STATION");
        when(dispatcher.isChannelEnabled(7L, "HOME_CARD_REMINDER", "STATION")).thenReturn(true);
    }

    @Test
    void 仅列出有权限且已绑定的概览并拒绝伪造选择() {
        provider("EXERCISE");
        provider("GITHUB");
        provider("READ");
        when(provider("DUOLINGO").isVisible(7L)).thenReturn(false);
        when(locks.findMatchedPaths(7L, "/dashboard/card/EXERCISE")).thenReturn(Set.of("/record/exercise"));
        var cards = service.list(7L);
        assertEquals(1, cards.size());
        assertEquals("overview.read", cards.getFirst().cardKey());
        assertEquals(0, cards.getFirst().isEnabled());
        assertEquals(1, service.toggle(7L, "overview.read", 1).isEnabled());
        verify(preferences).setReminder(7L, "overview.read", 1);
        for (var key : List.of("overview.exercise", "overview.github", "overview.duolingo", "section.reading")) {
            assertThrows(IllegalArgumentException.class, () -> service.toggle(7L, key, 1));
        }
    }

    @Test
    void 按首页顺序合并并隔离单卡和渠道故障() {
        provider("EXERCISE");
        var read = provider("READ");
        provider("NEW");
        when(provider("DUOLINGO").isPendingToday(7L)).thenThrow(new IllegalStateException());
        when(dispatcher.isChannelEnabled(7L, "HOME_CARD_REMINDER", "EMAIL")).thenReturn(true);
        doThrow(new IllegalStateException()).when(guard).sendOnce(eq(email), any(), any(), anyString());
        job.sendToday();
        verify(read, never()).isPendingToday(7L);
        var request = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(dispatcher).sendIfEnabled(request.capture());
        assertEquals("今日运动、新概览", request.getValue().textContent());
        assertEquals("home-card:" + LocalDate.now(ScheduledJobRules.ZONE) + ":7", request.getValue().dedupKey());
        verify(guard).sendOnce(station, user, request.getValue(), "今日运动、新概览");
        verify(mapper).reminderRecipients(7L);
    }

    @Test
    void 无未完成项不发送且未选卡片不查业务数据() {
        when(provider("EXERCISE").isPendingToday(7L)).thenReturn(false);
        var read = provider("READ");
        job.sendToday();
        verifyNoInteractions(guard, dispatcher, read);
    }

    @Test
    void 已关闭渠道不占用去重记录() {
        provider("EXERCISE");
        job.sendToday();
        verify(guard, never()).sendOnce(eq(email), any(), any(), anyString());
        verify(guard).sendOnce(eq(station), eq(user), any(), eq("今日运动"));
    }
}
