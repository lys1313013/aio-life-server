package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;

/** 只确认当前用户已查看的徽章，避免吞掉并发解锁提醒。 */
@Getter
@Setter
public class AchievementSeenReq {
    @NotEmpty
    @Size(max = 150)
    private List<@NotBlank String> codes;
}
