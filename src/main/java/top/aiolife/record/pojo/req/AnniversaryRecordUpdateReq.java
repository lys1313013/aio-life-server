package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.time.LocalDate;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** AnniversaryRecordUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class AnniversaryRecordUpdateReq extends UpdateFields {
    /** 是否固定到首页：0=否，1=是。 */
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isPinned;


    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate targetDate;

    @JsonSetter(nulls = Nulls.FAIL)
    private String type;

    private String remark;

    private String color;

    private String icon;

    public void setRemark(String remark) {
        this.remark = provided("remark", remark);
    }

    public void setColor(String color) {
        this.color = provided("color", color);
    }

    public void setIcon(String icon) {
        this.icon = provided("icon", icon);
    }
}
