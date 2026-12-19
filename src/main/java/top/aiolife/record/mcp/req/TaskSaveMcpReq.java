package top.aiolife.record.mcp.req;

import dev.langchain4j.model.output.structured.Description;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import lombok.Data;

@Data
public class TaskSaveMcpReq {
    @NotBlank @Size(max = 100)
    @Description("任务标题，最多 100 个字符")
    private String title;

    @Pattern(regexp = "^[1-9][0-9]*$")
    @Description("项目 ID 字符串，从 task_project_list 获取。省略时创建独立任务")
    private String projectId;

    @Min(0) @Max(2)
    @Description("优先级，0 普通、1 中、2 高，默认 0")
    private Integer priority;

    @Min(0) @Max(1)
    @Description("是否关注，0 否、1 是，默认 0")
    private Integer isStarred;

    @Description("计划日期，yyyy-MM-dd")
    private LocalDate plannedDate;

    @Description("截止日期，yyyy-MM-dd")
    private LocalDate dueDate;
}
