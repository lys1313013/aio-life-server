package top.aiolife.bankcard.pojo.req;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.id.AttachmentKey;

/** 新增银行卡默认没有标签和私人卡面。 */
@Getter
@Setter
public class BankCardReq extends BankCardFields {
    @NotNull
    @Min(0)
    private Integer sortOrder = 0;

    @NotNull
    @Size(max = 20)
    private List<@NotNull Long> tagIds = List.of();

    @NotNull
    @Size(max = 1)
    private List<@NotNull @Pattern(regexp = AttachmentKey.PATTERN) String> coverFileIds = List.of();
}
