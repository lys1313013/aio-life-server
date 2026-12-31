package top.aiolife.record.service.achievement;

import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.record.service.HomeSectionAccessGuard;
import top.aiolife.sso.service.SecondaryLockGuard;

/** 图鉴、来源和跨业务组合分别鉴权。已获得的徽章也须按读取时的权限重新过滤。 */
@Component
@RequiredArgsConstructor
public class AchievementAccess {
    private static final String MENU = "/profile/achievement";
    // 与一周生活分析相同，时迹和运动汇总也受统计、分类菜单的锁保护。
    private static final Map<String, List<String>> RELATED_LOCKS = Map.of(
            "/time/time-tracker", List.of("/time/dashboard", "/profile/category-management"),
            "/record/exercise", List.of("/profile/category-management"));
    private static final Map<String, List<String>> SOURCE_PATHS = AchievementCatalog.all().stream()
            .collect(Collectors.toUnmodifiableMap(AchievementDefinition::code, badge -> {
                var paths = new LinkedHashSet<>(badge.menuPaths());
                badge.menuPaths().forEach(path -> paths.addAll(RELATED_LOCKS.getOrDefault(path, List.of())));
                return List.copyOf(paths);
            }));
    private final HomeSectionAccessGuard menus;
    private final SecondaryLockGuard locks;
    private final AchievementAccount accounts;

    static List<String> menuPaths(AchievementDefinition badge) {
        return SOURCE_PATHS.get(badge.code());
    }

    record Scope(
            long userId,
            List<AchievementDefinition> catalog,
            Map<String, String> blocked,
            Map<String, String> accounts) {
        String lock(AchievementDefinition badge) {
            return menuPaths(badge).stream()
                    .map(blocked::get)
                    .filter(Objects::nonNull)
                    .findFirst()
                    .orElse(null);
        }

        String account(String platform) {
            return platform == null ? null : accounts.get(platform);
        }
    }

    Scope resolve(long userId, boolean interactive) {
        Set<String> visible = menus.accessibleMenus(userId);
        if (!visible.contains(MENU)) {
            if (!interactive) {
                return null;
            }
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问成就图鉴");
        }
        var catalog = AchievementCatalog.all().stream()
                .filter(badge -> visible.containsAll(badge.menuPaths()))
                .toList();
        var paths = new HashSet<>(Set.of(MENU));
        catalog.forEach(badge -> paths.addAll(menuPaths(badge)));
        var blocked = locks.blockedMenus(userId, paths, interactive);
        if (blocked.containsKey(MENU)) {
            if (!interactive) {
                return null;
            }
            throw new SecondaryLockRequiredException(blocked.get(MENU));
        }
        return new Scope(userId, catalog, blocked, accounts.keys(userId));
    }
}
