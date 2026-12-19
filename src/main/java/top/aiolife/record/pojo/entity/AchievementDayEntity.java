package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/** 第三方活动日期及已确认的日计数，不保存原始内容或凭据。 */
@Getter
@Setter
@TableName("achievement_day")
public class AchievementDayEntity extends BaseEntity {
    private Long userId;
    private String platform;
    private String accountKey;
    private LocalDate activityDate;
    private Integer activityCount;
}
