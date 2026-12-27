package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

@Getter
@Setter
@TableName("daily_status_option")
public class DailyStatusOptionEntity extends BaseEntity {
    private Long userId;
    private LocalDateTime lastUsedTime;
    private String statusText;
    private String stickerKey;
}
