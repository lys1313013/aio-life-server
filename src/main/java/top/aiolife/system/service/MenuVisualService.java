package top.aiolife.system.service;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import top.aiolife.sso.mapper.UserMapper;
import top.aiolife.system.pojo.vo.MenuRouteVO;
import top.aiolife.system.pojo.vo.MenuVisualVO;
import top.aiolife.system.pojo.vo.MenuVisualsVO;

/** 业务与菜单只在此关联，图标及颜色始终从当前菜单读取。 */
@Service
@RequiredArgsConstructor
public class MenuVisualService {
    public static final MenuVisualVO DEFAULT = new MenuVisualVO(null, null, null, "lucide:layout-dashboard", null);
    private static final Map<String, List<String>> MENU_PATHS = Map.ofEntries(
            Map.entry("time", List.of("/time/time-tracker", "/time/timeTracker")),
            Map.entry("todo", List.of("/task/todo", "/task-center/todo")),
            Map.entry("think", List.of("/record/think", "/my-hub/think")),
            Map.entry("goal", List.of("/task/goal", "/task-center/goal")),
            Map.entry("anniversary", List.of("/record/anniversary", "/my-hub/anniversary")),
            Map.entry("reading", List.of("/record/read", "/my-hub/read-record")),
            Map.entry("movie", List.of("/record/movie", "/my-hub/movie")),
            Map.entry("membership", List.of("/membership")),
            Map.entry("exercise", List.of("/record/exercise", "/my-hub/exercise")),
            Map.entry("github", List.of("/coding/github")),
            Map.entry("leetcode", List.of("/coding/leetcode")),
            Map.entry("weread", List.of("/record/weread", "/my-hub/weread")),
            Map.entry("memo", List.of("/record/memo", "/my-hub/memo")),
            Map.entry("income", List.of("/finance/income", "/finance-management/income")),
            Map.entry("expense", List.of("/finance/expense", "/finance-management/expense")),
            Map.entry("finance", List.of("/finance/dashboard", "/finance-management/dashboard")),
            Map.entry("video", List.of("/record/videoWatch", "/my-hub/videoWatch")),
            Map.entry("device", List.of("/my-hub/device")),
            Map.entry("wardrobe", List.of("/wardrobe")),
            Map.entry("shanbay", List.of("/record/shanbay", "/my-hub/shanbay")));
    private static final Map<String, MenuVisualVO> PUBLIC_VISUALS = Map.of(
            "links", new MenuVisualVO(null, null, null, "lucide:layout-grid", null),
            "duolingo", new MenuVisualVO(null, null, null, "svg:duolingo", null),
            "shanbay", new MenuVisualVO(null, null, null, "svg:shanbay", null));

    private final IMenuService menus;
    private final UserMapper users;

    private List<String> roles(long userId) {
        var user = users.selectById(userId);
        return user == null || !StringUtils.hasText(user.getRole())
                ? List.of("user")
                : Arrays.stream(user.getRole().split(","))
                        .map(String::trim)
                        .filter(StringUtils::hasText)
                        .toList();
    }

    /** 与 roleRoutes 一致，绑定提示和借用的卡片图标不参与授权。 */
    public Set<String> roleMenuPaths(long userId) {
        return menus.getRoleMenuPaths(roles(userId));
    }

    public MenuVisualsVO get(long userId, MenuClient client) {
        return resolve(menus.getMenuVisualNavigation(userId, roles(userId), client));
    }

    public MenuVisualsVO resolve(List<MenuRouteVO> tree, List<String> bindingRequiredPaths) {
        return resolve(new IMenuService.MenuVisualNavigation(tree, bindingRequiredPaths));
    }

    public static boolean isTimeMenu(String path) {
        return path != null && MENU_PATHS.get("time").contains(path);
    }

    private MenuVisualsVO resolve(IMenuService.MenuVisualNavigation navigation) {
        List<MenuVisualVO> all = new ArrayList<>();
        flatten(navigation.roleRoutes(), all);
        var menus = List.copyOf(all);
        flatten(navigation.cardOnlyRoutes(), all);
        Map<String, MenuVisualVO> byPath = new LinkedHashMap<>();
        all.forEach(menu -> byPath.putIfAbsent(menu.path(), menu));
        Map<String, MenuVisualVO> cards = new LinkedHashMap<>();
        for (var definition : HomeCardCatalog.ALL) {
            String key = definition.visualKey();
            MenuVisualVO visual = MENU_PATHS.getOrDefault(key, List.of()).stream()
                    .map(byPath::get)
                    .filter(java.util.Objects::nonNull)
                    .findFirst()
                    .orElse(PUBLIC_VISUALS.getOrDefault(key, DEFAULT));
            cards.put(definition.cardKey(), visual);
        }
        var paths = navigation.bindingRequiredPaths();
        return new MenuVisualsVO(menus, Map.copyOf(cards), paths.isEmpty() ? null : paths);
    }

    public static String normalizeIcon(Object configured) {
        if (!(configured instanceof String value)) {
            return DEFAULT.icon();
        }
        String icon = value.trim();
        return icon.matches("[a-z0-9]+(?:-[a-z0-9]+)*:[a-z0-9]+(?:-[a-z0-9]+)*") ? icon : DEFAULT.icon();
    }

    public static String normalizeColor(String configured) {
        if (configured == null) {
            return null;
        }
        String color = configured.trim();
        return color.matches("#[0-9a-fA-F]{6}") ? color : null;
    }

    private void flatten(List<MenuRouteVO> tree, List<MenuVisualVO> result) {
        if (tree == null) {
            return;
        }
        for (var menu : tree) {
            var meta = menu.getMeta();
            String title =
                    meta != null && meta.get("title") instanceof String name && !name.isBlank() ? name.trim() : null;
            String icon = normalizeIcon(meta == null ? null : meta.get("icon"));
            String color = normalizeColor(menu.getIconColor());
            result.add(new MenuVisualVO(
                    menu.getId() == null ? null : menu.getId().toString(), menu.getPath(), title, icon, color));
            flatten(menu.getChildren(), result);
        }
    }
}
