package top.aiolife.record.mcp.req;

import dev.langchain4j.model.output.structured.Description;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class TaskUpdateMcpReq {
    @NotBlank @Pattern(regexp = "^[1-9][0-9]*$")
    @Description("从 task_list 获取的任务 ID 字符串")
    private String id;

    @NotNull @Min(0)
    @Description("从 task_list 或最近一次保存结果取得的任务版本。发生冲突时重新查询后确认修改")
    private Integer version;

    @Size(max = 100) @Pattern(regexp = "\\s*\\S[\\s\\S]*")
    @Description("新任务标题，非空，最多 100 个字符")
    private String title;

    @Min(0) @Max(2)
    @Description("状态，0 待开始、1 进行中、2 已完成")
    private Integer status;

    @Min(0) @Max(2)
    @Description("优先级，0 普通、1 中、2 高")
    private Integer priority;

    @Min(0) @Max(1)
    @Description("关注，0 取消、1 关注")
    private Integer isStarred;
}
