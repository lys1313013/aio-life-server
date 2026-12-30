package top.aiolife.bankcard.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.id.AttachmentKey;

/** 完整编辑须显式提交标签和私人卡面列表，空数组清除。省略排序保留当前位置。 */
@Getter
@Setter
public class BankCardUpdateReq extends BankCardFields {
    @JsonSetter(nulls = Nulls.FAIL)
    @Min(0)
    private Integer sortOrder;

    @NotNull
    @Size(max = 20)
    private List<@NotNull Long> tagIds;

    @NotNull
    @Size(max = 1)
    private List<@NotNull @Pattern(regexp = AttachmentKey.PATTERN) String> coverFileIds;
}
