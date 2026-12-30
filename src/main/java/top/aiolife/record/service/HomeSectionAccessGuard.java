package top.aiolife.record.service;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.sso.service.SecondaryLockGuard;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.system.service.MenuClient;
import top.aiolife.system.service.MenuVisualService;

/** 聚合摘要仍要求所有来源业务的菜单权限及二级锁。 */
@Component
@RequiredArgsConstructor
public class HomeSectionAccessGuard {
    private final MenuVisualService visuals;
    private final SecondaryLockGuard locks;

    public void check(long userId, String... requiredMenus) {
        if (!accessibleMenus(userId).containsAll(Arrays.asList(requiredMenus))) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问此卡片的业务数据");
        }
        locks.checkMenus(userId, requiredMenus);
    }

    /** 一批统计来源共用一次权限读取，单个来源受限不影响其他来源。 */
    public Set<String> allowedSources(long userId, Set<String> required) {
        if (required.isEmpty()) {
            return Set.of();
        }
        var visible = visuals.roleMenuPaths(userId).stream()
                .map(SecondaryLockPolicy::canonicalMenu)
                .collect(Collectors.toCollection(HashSet::new));
        visible.retainAll(required);
        if (!visible.isEmpty()) {
            visible.removeAll(locks.blockedMenus(userId, visible, true).keySet());
        }
        return visible;
    }

    public Set<String> accessibleMenus(long userId) {
        return Stream.of(MenuClient.WEB, MenuClient.MOBILE)
                .flatMap(client -> visuals.get(userId, client).menus().stream())
                .map(menu -> SecondaryLockPolicy.canonicalMenu(menu.path()))
                .collect(Collectors.toSet());
    }
}
