package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;
import java.util.List;

/** failedSources 只包含来源标识，不包含账号、异常或第三方响应。 */
public record AchievementOverviewVO(
        List<AchievementItemVO> items,
        boolean refreshing,
        @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss") LocalDateTime updatedAt,
        List<String> failedSources,
        String wornCode) {}
