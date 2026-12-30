package top.aiolife.record.service.achievement;

import java.util.List;

/** 不可变成就定义，编号也是徽章资源键。跨模块成就需同时检查所有来源菜单。 */
public record AchievementDefinition(
        String code,
        String category,
        String name,
        String condition,
        int target,
        String unit,
        boolean hidden,
        String platform,
        List<String> menuPaths) {
    public AchievementDefinition {
        menuPaths = List.copyOf(menuPaths);
    }
}
