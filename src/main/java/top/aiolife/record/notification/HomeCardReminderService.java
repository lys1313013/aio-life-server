package top.aiolife.record.notification;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import top.aiolife.record.pojo.vo.DashboardCardVO;
import top.aiolife.record.pojo.vo.HomeCardReminderVO;
import top.aiolife.record.provider.CardUnavailableException;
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
        return eligible(userId, false).stream()
                .map(item -> new HomeCardReminderVO(
                        item.card().cardKey(), item.card().title(), item.card().selected() ? 1 : 0))
                .toList();
    }

    public HomeCardReminderVO toggle(long userId, String key, int enabled) {
        var card = list(userId).stream()
                .filter(item -> item.cardKey().equals(key))
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("卡片不可用，请刷新后重试"));
        preferences.setReminder(userId, key, enabled);
        return new HomeCardReminderVO(key, card.title(), enabled);
    }

    public record VisibleCard(DashboardCardVO card, boolean reminderEnabled) {}

    /** 普通概览保留提醒关闭的卡片，先检查展示与访问条件，再读取实时数据。 */
    public List<VisibleCard> visibleCards(long userId) {
        var cards = new ArrayList<VisibleCard>();
        for (var item : eligible(userId, false)) {
            DashboardCardVO card;
            try {
                card = item.provider().getCard(userId);
            } catch (CardUnavailableException ex) {
                // MCP 聚合查询中保留失败卡片，不中断其余概览。
                card = new DashboardCardVO();
                card.setType(item.provider().getType());
                card.setTitle(item.card().title());
                card.setTotalTitle(item.provider().getTotalTitle());
                card.setValue(ex.getMessage());
            }
            if (card != null) {
                cards.add(new VisibleCard(card, item.card().selected()));
            }
        }
        return cards;
    }

    /** 通用 MCP 查询配置时只需类型和顺序，不加载实时数据。 */
    public List<String> visibleTypes(long userId) {
        return eligible(userId, false).stream()
                .map(item -> item.provider().getType())
                .toList();
    }

    public boolean isVisible(long userId, String type) {
        return type != null && !eligible(userId, false, type).isEmpty();
    }

    /** 定时任务与 MCP 共用当天未完成判定，只返回已开启提醒的卡片。 */
    public List<String> pendingTitles(long userId) {
        var pending = new ArrayList<String>();
        for (var item : eligible(userId, true)) {
            try {
                if (item.provider().isPendingToday(userId)) {
                    pending.add(item.card().title());
                }
            } catch (RuntimeException ex) {
                log.warn(
                        "跳过状态查询失败的概览 userId={} card={} type={}",
                        userId,
                        item.card().cardKey(),
                        ex.getClass().getSimpleName());
            }
        }
        return pending;
    }

    private record Candidate(Overview card, DashboardCardProvider provider) {}

    private List<Candidate> eligible(long userId, boolean selectedOnly) {
        return eligible(userId, selectedOnly, null);
    }

    private List<Candidate> eligible(long userId, boolean selectedOnly, String onlyType) {
        var menus = access.accessibleMenus(userId);
        var candidates = new ArrayList<Candidate>();
        for (var card : preferences.enabledOverview(userId)) {
            if (selectedOnly && !card.selected()) {
                continue;
            }
            String type = card.cardKey().substring("overview.".length()).toUpperCase(Locale.ROOT);
            if (onlyType != null && !onlyType.equals(type)) {
                continue;
            }
            var provider = dashboard.provider(type);
            if (provider == null) {
                continue;
            }
            String path = "/dashboard/card/" + type;
            var required = SecondaryLockPolicy.requestMenus(path);
            required.removeAll(Set.of("/", "/workspace"));
            if (!menus.containsAll(required)
                    || !locks.findMatchedPaths(userId, path).isEmpty()) {
                continue;
            }
            try {
                if (provider.isVisible(userId)) {
                    candidates.add(new Candidate(card, provider));
                }
            } catch (RuntimeException ex) {
                log.warn(
                        "跳过可见性查询失败的概览 userId={} card={} type={}",
                        userId,
                        card.cardKey(),
                        ex.getClass().getSimpleName());
            }
        }
        return candidates;
    }
}
