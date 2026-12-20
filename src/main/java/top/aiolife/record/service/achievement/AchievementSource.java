package top.aiolife.record.service.achievement;

import java.time.LocalDate;
import java.util.Map;

/** 按当前用户和业务日计算。缺少可靠依据时省略该项，不能以零覆盖已知结果。 */
public interface AchievementSource {
    /** 单一菜单下的本地来源可在查询前整体跳过，组合来源仍按各徽章的权限过滤。 */
    default String requiredMenu() {
        return null;
    }

    Map<String, AchievementProgress> evaluate(long userId, LocalDate today);
}
