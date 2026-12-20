package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 用户徽章进度。unlockedAt 记录首次授予时间，reachedOn 记录可确认的达成日。 */
@Getter
@Setter
@TableName("user_achievement")
public class UserAchievementEntity extends BaseEntity {
    private Long userId;
    private String badgeCode;
    private String accountKey;
    private Integer progress;
    private LocalDateTime checkedAt;
    private LocalDate trackingSince;
    private LocalDate reachedOn;
    private LocalDateTime unlockedAt;
    private LocalDateTime seenAt;
    private Integer isWorn;
}
