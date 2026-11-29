package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

/** ThoughtUpdateReq：仅包含接口允许写入的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class ThoughtUpdateReq {

    private String content;

    @Schema(description = "闪念备注，省略时保留，空字符串或 null 表示清空")
    @JsonSetter(nulls = Nulls.AS_EMPTY)
    private String remark;

    private Integer isPinned;

    private Boolean hiddenContent;
}
