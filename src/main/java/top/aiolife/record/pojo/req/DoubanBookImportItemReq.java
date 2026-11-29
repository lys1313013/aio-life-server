package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import lombok.Data;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

import java.time.LocalDate;

/**
 * 豆瓣阅读 Excel 中的一行记录。
 */
@Data
public class DoubanBookImportItemReq {

    private Integer rowNumber;

    private String doubanSubjectId;

    private String title;

    private String author;

    private String publication;

    private String url;

    private ProgressStatusEnum status;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate markedDate;

    private Integer rating;

    private String remark;
}
