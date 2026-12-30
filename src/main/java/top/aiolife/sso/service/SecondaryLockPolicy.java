package top.aiolife.sso.service;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** 二级锁的业务映射。前端菜单路径与后端路由不可直接互换。 */
public final class SecondaryLockPolicy {
    private SecondaryLockPolicy() {}

    private static final Map<String, List<String>> ROUTES = Map.ofEntries(
            Map.entry("/task/todo", List.of("/tasks")),
            Map.entry("/task/goal", List.of("/goals")),
            Map.entry("/query/views", List.of("/statistics/admin")),
            Map.entry("/time/time-tracker", List.of("/timeRecord")),
            Map.entry("/time/dashboard", List.of("/timeRecord")),
            Map.entry("/time/my-categories", List.of("/timeTrackerCategory")),
            Map.entry("/time/category-admin", List.of("/timeTrackerCategory/admin")),
            Map.entry("/record/password", List.of("/password")),
            Map.entry("/record/body-profile", List.of("/body-profile")),
            Map.entry("/record/daily-status", List.of("/daily-status-records")),
            Map.entry("/record/life-footprints", List.of("/life-footprints")),
            Map.entry("/record/exercise", List.of("/exerciseRecord", "/dashboard/card/EXERCISE")),
            Map.entry(
                    "/my-hub/exercise/category-config",
                    List.of("/userDictData", "/userDictType", "/exerciseRecord/types")),
            Map.entry("/record/videoWatch", List.of("/b-video")),
            Map.entry("/record/think", List.of("/thought")),
            Map.entry("/record/memo", List.of("/memo")),
            Map.entry("/record/event-records", List.of("/event-records")),
            Map.entry("/profile/achievement", List.of("/achievements")),
            Map.entry("/record/milestone", List.of("/milestones")),
            Map.entry("/record/anniversary", List.of("/anniversaryRecords")),
            Map.entry("/my-hub/honor", List.of("/honorRecords", "/honorCategories")),
            Map.entry("/record/movie", List.of("/movie")),
            Map.entry("/record/read", List.of("/read-record")),
            Map.entry("/record/weread", List.of("/weread", "/dashboard/card/READ", "/home/sections/weread-stats")),
            Map.entry("/relationship/graph", List.of("/relationships")),
            Map.entry("/my-hub/feedback", List.of("/feedback")),
            Map.entry("/finance/bank-cards", List.of("/bank-cards")),
            Map.entry("/finance/income", List.of("/income")),
            Map.entry("/finance/expense", List.of("/expense")),
            Map.entry("/finance/import", List.of("/expense/saveBatch", "/bill-import")),
            Map.entry("/finance/dashboard", List.of("/income/statistics", "/expense/statistics")),
            Map.entry("/my-hub/device", List.of("/device")),
            Map.entry("/wardrobe", List.of("/wardrobe")),
            Map.entry("/household", List.of("/household")),
            Map.entry("/membership", List.of("/membership")),
            Map.entry("/coding/github", List.of("/github", "/dashboard/card/GITHUB")),
            Map.entry("/coding/leetcode", List.of("/leetcode", "/dashboard/card/LEETCODE")),
            Map.entry("/coding/csdn", List.of("/csdn")),
            Map.entry("/message", List.of("/message")),
            Map.entry("/system/user", List.of("/user-center")),
            Map.entry("/system/menu", List.of("/menu/admin")),
            Map.entry("/system/user-dict", List.of("/userDictData/admin", "/userDictType")),
            Map.entry("/system/feedback", List.of("/feedback/admin")),
            Map.entry("/system/config", List.of("/system-config")),
            Map.entry("/system/wechat-bill-rules", List.of("/system/wechat-bill-rules")),
            Map.entry("/system/wardrobe-categories", List.of("/system/wardrobe-categories")),
            Map.entry("/system/membership-providers", List.of("/system/membership-providers")),
            Map.entry("/system/operation-log", List.of("/system/logs/operation")),
            Map.entry("/system/access-log", List.of("/system/logs/access")),
            Map.entry("/config-management/sysDictType", List.of("/sysDictType")),
            Map.entry("/config-management/sysDictData", List.of("/sysDictData")),
            Map.entry("/mcp/tools", List.of("/mcp")),
            Map.entry("/mcp/api-keys", List.of("/api-key")),
            Map.entry("/", List.of("/dashboard", "/home/sections")),
            Map.entry("/workspace", List.of("/dashboard", "/home/sections")));

    public static String canonicalMenu(String path) {
        if (path == null) {
            return "";
        }
        return switch (path) {
            case "/task-center/todo" -> "/task/todo";
            case "/task-center/goal" -> "/task/goal";
            case "/password-manager" -> "/record/password";
            case "/my-hub/read-record" -> "/record/read";
            case "/relationship" -> "/relationship/graph";
            case "/feedback" -> "/my-hub/feedback";
            default ->
                path.startsWith("/finance-management/")
                        ? path.replace("/finance-management/", "/finance/")
                        : Set.of(
                                                "/my-hub/videoWatch",
                                                "/my-hub/memo",
                                                "/my-hub/event-record",
                                                "/my-hub/milestone",
                                                "/my-hub/anniversary")
                                        .contains(path)
                                ? path.replace("/my-hub/", "/record/")
                                : path;
        };
    }

    public static boolean under(String path, String prefix) {
        return path != null && (path.equals(prefix) || path.startsWith(prefix + "/"));
    }

    public static Set<String> requestMenus(String path) {
        Set<String> result = new HashSet<>();
        ROUTES.forEach((menu, routes) -> {
            if (routes.stream().anyMatch(route -> under(path, route))) {
                result.add(menu);
            }
        });
        if (under(path, "/timeTrackerCategory/admin")) {
            result.remove("/time/my-categories");
        }
        if (under(path, "/feedback/admin")) {
            result.remove("/my-hub/feedback");
        }
        if (under(path, "/userDictData/admin")) {
            result.remove("/my-hub/exercise/category-config");
        }
        // 平台和内置图标目录是共享元数据，不属于个人会员记录。
        if ("/membership/providers".equals(path) || "/membership/provider-icons".equals(path)) {
            result.remove("/membership");
        }
        if (path != null && (path.startsWith("/income/statistics") || path.startsWith("/expense/statistics"))) {
            result.add("/finance/dashboard");
        }
        if (path != null && path.matches("/expense/[^/]+/device")) {
            result.add("/my-hub/device");
        }
        return result;
    }

    /** 一个通用操作可能聚合多个模块的数据，除业务路由本身外还要校验来源菜单。 */
    public static Set<String> relatedApiMenus(String path) {
        if (under(path, "/timeRecord")) {
            return Set.of("/record/exercise");
        }
        if (under(path, "/creative-works") || under(path, "/capture/douban")) {
            return Set.of("/record/movie", "/record/read");
        }
        if (under(path, "/capture/purchase")) {
            return Set.of("/wardrobe", "/my-hub/device", "/household");
        }
        if ("/capture/options".equals(path)) {
            return Set.of("/record/movie", "/record/read", "/wardrobe", "/my-hub/device", "/household");
        }
        return Set.of();
    }

    /** 文件路径不含业务模块，下载按已有附件的用途检查，上传按请求用途检查。 */
    public static String attachmentMenu(String type) {
        if (type == null) {
            throw new IllegalArgumentException("缺少文件业务类型");
        }
        return switch (type) {
            case "wardrobe_item_cover" -> "/wardrobe";
            case "household_item_cover" -> "/household";
            case "bank_card_face", "bank_card_template_face" -> "/finance/bank-cards";
            case "movie_cover" -> "/record/movie";
            case "read_cover" -> "/record/read";
            case "device_cover" -> "/my-hub/device";
            case "honor_record" -> "/my-hub/honor";
            case "event_record" -> "/record/event-records";
            case "feedback", "feedback_comment" -> "/my-hub/feedback";
            case "b_video_cover" -> "/record/videoWatch";
            case "avatar", "cbti_personality_image" -> null;
            default -> throw new IllegalArgumentException("未登记的文件业务类型");
        };
    }

    public static Set<String> toolMenus(String name) {
        Set<String> menus = new HashSet<>(
                switch (name) {
                    case "aio_life_skill", "api_search", "api_describe", "api_query", "api_write" -> Set.<String>of();
                    case "task_list", "task_project_list", "task_save", "task_update" -> Set.of("/task/todo");
                    case "goal_query", "goal_progress_update" -> Set.of("/task/goal");
                    case "time_record_save", "time_record_update", "time_record_queryByDateRange" ->
                        Set.of("/time/time-tracker", "/time/dashboard");
                    case "time_tracker_category_list" -> Set.of("/time/my-categories");
                    case "thought_save" -> Set.of("/record/think");
                    case "b_video_query", "b_video_statistics" -> Set.of("/record/videoWatch");
                    case "movie_query" -> Set.of("/record/movie");
                    case "read_record_query" -> Set.of("/record/read");
                    case "anniversary_query" -> Set.of("/record/anniversary");
                    case "dashboard_cards", "dashboard_pending_reminders" ->
                        Set.of(
                                "/",
                                "/workspace",
                                "/record/exercise",
                                "/coding/leetcode",
                                "/coding/github",
                                "/record/weread");
                    // 具体媒体业务在解析 URL 后检查，避免锁电影时阻断书籍录入。
                    case "douban_wishlist_add" -> Set.<String>of();
                    default -> throw new IllegalArgumentException("工具尚未配置二级锁业务映射");
                });
        menus.add("/mcp/tools");
        return menus;
    }
}
