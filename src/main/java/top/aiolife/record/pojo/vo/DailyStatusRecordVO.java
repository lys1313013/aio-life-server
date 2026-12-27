package top.aiolife.record.pojo.vo;

import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

@Getter
@Setter
public class DailyStatusRecordVO {
    private Long id;
    private LocalDate statusDate;
    private String statusText;
    private String stickerKey;
}
