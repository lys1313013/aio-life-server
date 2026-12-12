package top.aiolife.record.pojo.query;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;
import top.aiolife.record.pojo.enums.ProgressStatusEnum;

/** BVideoQuery：仅包含接口支持筛选的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class BVideoQuery {

    private ProgressStatusEnum status;

    /** 按标题、作者或笔记搜索。 */
    private String keyword;
}
