package top.aiolife.record.notification;

import cn.dev33.satoken.stp.StpUtil;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import top.aiolife.record.mcp.DashboardMcpTools;
import top.aiolife.record.mcp.vo.DashboardCardMcpVO;
import top.aiolife.record.pojo.vo.DashboardCardVO;
import top.aiolife.record.provider.CardUnavailableException;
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

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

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
    private final NotificationPreferenceService notificationPreferences = mock(NotificationPreferenceService.class);
    private final WechatSubscriptionService wechat = mock(WechatSubscriptionService.class);
    private final NotificationSendGuard guard = mock(NotificationSendGuard.class);
    private final HomeCardReminderJob job = new HomeCardReminderJob(
            mapper, users, service, List.of(email, station), notificationPreferences, wechat, guard);
    private final UserEntity user = new UserEntity();

    private DashboardCardProvider provider(String type) {
        var provider = mock(DashboardCardProvider.class);
        when(dashboard.provider(type)).thenReturn(provider);
        when(provider.getType()).thenReturn(type);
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
        when(preferences.enabledOverview(7L))
                .thenReturn(List.of(
                        new Overview("overview.exercise", "今日运动", 0, true),
                        new Overview("overview.read", "今日阅读", 1, false),
                        new Overview("overview.duolingo", "多邻国", 2, true),
                        new Overview("overview.github", "GitHub", 3, true),
                        new Overview("overview.new", "新概览", 4, true)));
        when(email.getChannel()).thenReturn("EMAIL");
        when(station.getChannel()).thenReturn("STATION");
        when(notificationPreferences.isChannelEnabled(7L, "HOME_CARD_REMINDER", "STATION"))
                .thenReturn(true);
    }

    @Test
    void MCP单张概览请求失败时仍返回其他卡片() {
        var exercise = provider("EXERCISE");
        var duolingo = provider("DUOLINGO");
        when(exercise.getCard(7L)).thenThrow(new CardUnavailableException());
        var detail = new DashboardCardVO();
        detail.setValue("已打卡");
        when(duolingo.getCard(7L)).thenReturn(detail);

        var cards = service.visibleCards(7L);
        assertEquals("网络异常，请重试", cards.getFirst().card().getValue());
        assertEquals("已打卡", cards.get(1).card().getValue());
    }

    @Test
    void MCP按首页顺序显示并只提醒已选且明确未完成的卡片() {
        var hidden = provider("SHANBAY");
        var exercise = provider("EXERCISE");
        var read = provider("READ");
        var duolingo = provider("DUOLINGO");
        var github = provider("GITHUB");
        for (var provider : List.of(exercise, read, duolingo)) {
            var card = new DashboardCardVO();
            card.setType(provider.getType());
            when(provider.getCard(7L)).thenReturn(card);
        }
        when(duolingo.isPendingToday(7L)).thenReturn(false);
        var tools = new DashboardMcpTools(service);
        try (var login = mockStatic(StpUtil.class)) {
            login.when(StpUtil::getLoginIdAsLong).thenReturn(7L);
            var cards = tools.dashboard_cards();
            assertEquals(
                    List.of("EXERCISE", "READ", "DUOLINGO"),
                    cards.stream().map(DashboardCardMcpVO::getType).toList());
            assertEquals(
                    List.of(true, false, true),
                    cards.stream().map(DashboardCardMcpVO::isReminderEnabled).toList());
            assertEquals(List.of("今日运动"), tools.dashboard_pending_reminders());
            verify(read, never()).isPendingToday(7L);
            verifyNoInteractions(hidden, github);

            when(preferences.enabledOverview(7L)).thenReturn(List.of());
            assertEquals(List.of(), tools.dashboard_cards());
            assertEquals(List.of(), tools.dashboard_pending_reminders());
            verify(exercise).getCard(7L);
            verify(exercise).isPendingToday(7L);
        }
    }

    @Test
    void MCP单卡仅核对目标绑定且查询配置不加载实时数据() {
        var exercise = provider("EXERCISE");
        var read = provider("READ");
        var hidden = provider("SHANBAY");
        assertFalse(service.isVisible(7L, "SHANBAY"));
        assertTrue(service.isVisible(7L, "READ"));
        verifyNoInteractions(exercise, hidden);
        assertEquals(List.of("EXERCISE", "READ"), service.visibleTypes(7L));
        verify(read, never()).getCard(7L);
        verify(exercise, never()).getCard(7L);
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
        when(notificationPreferences.isChannelEnabled(7L, "HOME_CARD_REMINDER", "EMAIL"))
                .thenReturn(true);
        doThrow(new IllegalStateException()).when(guard).sendOnce(eq(email), any(), any(), anyString());
        job.sendToday();
        verify(read, never()).isPendingToday(7L);
        var request = ArgumentCaptor.forClass(NotificationRequest.class);
        verify(wechat).sendIfEnabled(request.capture());
        assertEquals("今日运动、新概览", request.getValue().textContent());
        assertEquals(
                "home-card:" + LocalDate.now(ScheduledJobRules.ZONE) + ":7",
                request.getValue().dedupKey());
        verify(guard).sendOnce(station, user, request.getValue(), "今日运动、新概览");
        verify(mapper).reminderRecipients(7L);
    }

    @Test
    void 无未完成项不发送且未选卡片不查业务数据() {
        when(provider("EXERCISE").isPendingToday(7L)).thenReturn(false);
        var read = provider("READ");
        job.sendToday();
        verifyNoInteractions(guard, notificationPreferences, wechat, read);
    }

    @Test
    void 已关闭渠道不占用去重记录() {
        provider("EXERCISE");
        job.sendToday();
        verify(guard, never()).sendOnce(eq(email), any(), any(), anyString());
        verify(guard).sendOnce(eq(station), eq(user), any(), eq("今日运动"));
    }
}
