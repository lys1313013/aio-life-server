package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.util.List;
import lombok.Data;

@Data
public class ExpenseTagBatchReq {
    @NotEmpty
    @Size(max = 200)
    private List<String> expenseIds;

    @NotEmpty
    private List<String> tagIds;

    @NotBlank
    @Pattern(regexp = "ADD|REMOVE")
    private String action;
}
