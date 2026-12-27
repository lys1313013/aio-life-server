package top.aiolife.record.pojo.vo;

import java.util.List;
import lombok.AllArgsConstructor;
import lombok.Getter;

/** 写入后的完整日期范围，包含并发提交时被跳过的记录。 */
@Getter
@AllArgsConstructor
public class DailyStatusBatchVO {
    private int insertedCount;
    private int skippedCount;
    private List<DailyStatusRecordVO> records;
}
