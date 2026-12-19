package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDate;
import java.util.List;

/** current 为空表示尚未获得可靠进度。已获得的徽章返回达成日，无法还原时返回首次授予日。 */
public record AchievementItemVO(
        String code,
        String category,
        String name,
        String condition,
        Integer current,
        Integer target,
        String unit,
        boolean hidden,
        boolean unlocked,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate unlockedOn,
        boolean unread,
        String lockedMenuPath,
        @JsonFormat(pattern = "yyyy-MM-dd") LocalDate trackingSince,
        List<String> menuPaths) {}
