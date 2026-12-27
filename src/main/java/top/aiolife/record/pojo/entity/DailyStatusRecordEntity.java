package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

@Getter
@Setter
@TableName("daily_status_record")
public class DailyStatusRecordEntity extends BaseEntity {
    private Long userId;
    private LocalDate statusDate;
    private String statusText;
    private String stickerKey;
}
