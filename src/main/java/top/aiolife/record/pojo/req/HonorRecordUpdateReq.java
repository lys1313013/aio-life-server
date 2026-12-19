package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import java.time.LocalDate;
import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/** HonorRecordUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class HonorRecordUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    private String description;

    @JsonFormat(pattern = "yyyy-MM-dd")
    @JsonSetter(nulls = Nulls.FAIL)
    private LocalDate honorDate;

    private String issuer;

    private String level;

    private Long categoryId;

    private String customCategory;

    /** 标签数组 */
    @JsonSetter(nulls = Nulls.FAIL)
    private List<String> tags;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isTop;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isPublic;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    @JsonSetter(nulls = Nulls.FAIL)
    private List<@Pattern(regexp = AttachmentKey.PATTERN) String> fileIds;

    public void setDescription(String description) {
        this.description = provided("description", description);
    }

    public void setIssuer(String issuer) {
        this.issuer = provided("issuer", issuer);
    }

    public void setLevel(String level) {
        this.level = provided("level", level);
    }

    public void setCategoryId(Long categoryId) {
        this.categoryId = provided("categoryId", categoryId);
    }

    public void setCustomCategory(String customCategory) {
        this.customCategory = provided("customCategory", customCategory);
    }
}
