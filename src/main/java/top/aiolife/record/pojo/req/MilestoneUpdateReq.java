package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.OptBoolean;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** MilestoneUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class MilestoneUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    private String description;

    @Schema(description = "开始日期，格式 yyyy-MM-dd；省略时保留原日期")
    @JsonFormat(shape = JsonFormat.Shape.STRING, lenient = OptBoolean.FALSE)
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate date;

    @Schema(description = "结束日期，格式 yyyy-MM-dd；省略时保留，显式 null 时清空")
    @JsonFormat(shape = JsonFormat.Shape.STRING, lenient = OptBoolean.FALSE)
    private LocalDate endDate;

    @JsonSetter(nulls = Nulls.FAIL)
    private String type;

    private List<String> tags;

    public void setDescription(String description) {
        this.description = provided("description", description);
    }

    public void setEndDate(LocalDate endDate) {
        this.endDate = provided("endDate", endDate);
    }

    public void setTags(List<String> tags) {
        this.tags = provided("tags", tags);
    }
}
