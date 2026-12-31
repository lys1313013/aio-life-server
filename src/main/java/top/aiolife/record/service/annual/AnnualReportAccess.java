package top.aiolife.record.service.annual;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;
import top.aiolife.core.exception.SecondaryLockRequiredException;
import top.aiolife.sso.service.IUserService;
import top.aiolife.sso.service.SecondaryLockMenuResolver;
import top.aiolife.sso.service.SecondaryLockPolicy;
import top.aiolife.system.pojo.vo.MenuRouteVO;
import top.aiolife.system.service.IMenuService;
import top.aiolife.system.service.MenuClient;

/** 年报是个人中心的子页面。先校验角色、账号绑定和当前会话的解锁时间，再决定可查询的来源。 */
@Component
@RequiredArgsConstructor
class AnnualReportAccess {
    private static final String PROFILE = "/profile";
    private final IMenuService menus;
    private final IUserService users;
    private final SecondaryLockMenuResolver locks;

    enum Source {
        TIME("/time/time-tracker", "/time/dashboard", "/profile/category-management"),
        EXERCISE("/record/exercise", "/profile/category-management"),
        BOOK("/record/read"),
        MOVIE("/record/movie"),
        THOUGHT("/record/think"),
        MEMO("/record/memo"),
        TASK("/task/todo"),
        GOAL("/task/goal"),
        EVENT("/record/event-records"),
        MILESTONE("/record/milestone"),
        DEVICE("/my-hub/device"),
        CLOTHING("/wardrobe"),
        OUTFIT("/wardrobe"),
        HOUSEHOLD("/household"),
        MEMBERSHIP("/membership"),
        FOOTPRINT("/record/life-footprints"),
        STATUS("/record/daily-status"),
        HONOR("/my-hub/honor");

        private final List<String> paths;

        Source(String... paths) {
            this.paths = List.of(paths);
        }
    }

    record Scope(Set<Source> allowed, String lockedMenuPath, Integer expiresInMillis) {}

    Scope resolve(long userId) {
        var roles = users.listRoles(userId);
        var visible = paths(menus.getAccessibleMenuTree(userId, roles, MenuClient.MOBILE));
        if (!visible.contains(PROFILE)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "无权访问个人年度报告");
        }
        // 时迹由移动端底栏进入，默认的时迹菜单仅在 Web 树中。只补这一项的授权。
        String tracker = Source.TIME.paths.getFirst();
        if (!visible.contains(tracker)
                && paths(menus.getAccessibleMenuTree(userId, roles, MenuClient.WEB))
                        .contains(tracker)) {
            visible.add(tracker);
        }
        var sources = Arrays.stream(Source.values())
                .filter(s -> visible.contains(s.paths.getFirst()))
                .toList();
        var relevant = new HashSet<>(Set.of(PROFILE));
        sources.forEach(source -> relevant.addAll(source.paths));
        var required = locks.locksByMenu(userId, relevant);
        Map<String, Integer> grants = required.isEmpty() ? Map.of() : users.getSecondaryUnlocks(userId);
        Set<String> used = new HashSet<>(required.getOrDefault(PROFILE, Set.of()));
        for (var path : used) {
            if (!grants.containsKey(path)) {
                throw new SecondaryLockRequiredException(path);
            }
        }
        var allowed = EnumSet.noneOf(Source.class);
        String locked = null;
        for (var source : sources) {
            var paths = source.paths.stream()
                    .flatMap(path -> required.getOrDefault(path, Set.of()).stream())
                    .toList();
            String missing = paths.stream()
                    .filter(path -> !grants.containsKey(path))
                    .findFirst()
                    .orElse(null);
            if (missing == null) {
                allowed.add(source);
                used.addAll(paths);
            } else if (locked == null) {
                locked = missing;
            }
        }
        Integer ttl = used.stream().map(grants::get).min(Integer::compareTo).orElse(null);
        return new Scope(allowed, locked, ttl);
    }

    private static Set<String> paths(List<MenuRouteVO> tree) {
        var result = new HashSet<String>();
        for (var route : tree) {
            result.add(SecondaryLockPolicy.canonicalMenu(route.getPath()));
            if (route.getChildren() != null) {
                result.addAll(paths(route.getChildren()));
            }
        }
        return result;
    }
}
