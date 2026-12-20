package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

/** 佩戴会替换当前选择，摘下仅作用于路径指定的徽章。 */
@Getter
@Setter
public class AchievementWearReq {
    @NotNull
    private Boolean worn;
}
