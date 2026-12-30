package top.aiolife.bankcard.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.id.AttachmentKey;
import top.aiolife.core.web.UpdateFields;

/** 公共卡面局部修改。省略图片时不操作附件。 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class BankCardCoverTemplateUpdateReq extends UpdateFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 100)
    @Pattern(regexp = "(?s).*\\S.*", message = "卡面名称不能为空")
    private String name;

    @JsonSetter(nulls = Nulls.FAIL)
    private Long bankId;

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = "debit|credit")
    private String cardType;

    @Size(max = 1000)
    private String sourceUrl;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    @Max(1)
    private Integer isEnabled;

    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    private Integer sortOrder;

    @JsonSetter(nulls = Nulls.FAIL)
    @Pattern(regexp = AttachmentKey.PATTERN)
    private String fileId;

    public void setSourceUrl(String value) {
        sourceUrl = provided("sourceUrl", value);
    }
}
