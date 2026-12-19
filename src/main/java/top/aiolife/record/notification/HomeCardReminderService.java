package top.aiolife.record.notification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.pojo.vo.HomeCardReminderVO;
import top.aiolife.record.provider.DashboardCardProvider;
import top.aiolife.record.service.DashboardService;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.system.service.HomeCardPreferenceService;
import top.aiolife.system.service.HomeCardPreferenceService.Overview;

/** 列表、保存和定时检查共用首页概览的可见性规则，不在后台解锁。 */
@Slf4j
@Service
@RequiredArgsConstructor
public class HomeCardReminderService {
    private final DashboardService dashboard;
    private final HomeCardPreferenceService preferences;
    private final HomeSectionAccessGuard access;
    private final SecondaryLockMenuResolver locks;

    public List<HomeCardReminderVO> list(long userId) {
        return eligible(userId, false).stream().map(item -> new HomeCardReminderVO(
                item.card().cardKey(), item.card().title(), item.card().selected() ? 1 : 0)).toList();
    }

    public HomeCardReminderVO toggle(long userId, String key, int enabled) {
        var card = list(userId).stream().filter(item -> item.cardKey().equals(key)).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("卡片不可用，请刷新后重试"));
        preferences.setReminder(userId, key, enabled);
        return new HomeCardReminderVO(key, card.title(), enabled);
    }

    List<String> pendingTitles(long userId) {
        var pending = new ArrayList<String>();
        for (var item : eligible(userId, true)) {
            try {
                if (item.provider().isPendingToday(userId)) pending.add(item.card().title());
            } catch (RuntimeException ex) {
                log.warn("跳过状态查询失败的概览 userId={} card={} type={}",
                        userId, item.card().cardKey(), ex.getClass().getSimpleName());
            }
        }
        return pending;
    }

    private record Candidate(Overview card, DashboardCardProvider provider) {}

    private List<Candidate> eligible(long userId, boolean selectedOnly) {
        var menus = access.accessibleMenus(userId);
        var candidates = new ArrayList<Candidate>();
        for (var card : preferences.enabledOverview(userId)) {
            if (selectedOnly && !card.selected()) continue;
            String type = card.cardKey().substring("overview.".length()).toUpperCase(Locale.ROOT);
            var provider = dashboard.provider(type);
            if (provider == null) continue;
            String path = "/dashboard/card/" + type;
            var required = SecondaryLockPolicy.requestMenus(path);
            required.removeAll(Set.of("/", "/workspace"));
            if (!menus.containsAll(required) || !locks.findMatchedPaths(userId, path).isEmpty()) continue;
            try {
                if (provider.isVisible(userId)) candidates.add(new Candidate(card, provider));
            } catch (RuntimeException ex) {
                log.warn("跳过可见性查询失败的概览 userId={} card={} type={}",
                        userId, card.cardKey(), ex.getClass().getSimpleName());
            }
        }
        return candidates;
    }
}
