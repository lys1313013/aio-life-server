package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonFormat;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import lombok.Data;
import tools.jackson.databind.annotation.JsonDeserialize;
import top.aiolife.core.json.LocalDateTimeInputDeserializer;

/** 任务和步骤一起保存，独立任务无需项目。 */
@Data
public class TaskCreateReq {
    @Schema(description = "可选项目 ID，取自 /tasks/projects，空值表示独立任务")
    @Positive
    private Long projectId;

    @NotBlank
    @Size(max = 100)
    private String title;

    @Size(max = 1000)
    private String remark;

    @NotNull
    @Min(0)
    @Max(2)
    private Integer status;

    @NotNull
    @Min(0)
    @Max(2)
    private Integer priority;

    @NotNull
    @Min(0)
    @Max(1)
    private Integer isStarred;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate plannedDate;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonDeserialize(using = LocalDateTimeInputDeserializer.class)
    private LocalDateTime startTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    @JsonDeserialize(using = LocalDateTimeInputDeserializer.class)
    private LocalDateTime endTime;

    @JsonFormat(pattern = "yyyy-MM-dd")
    private LocalDate dueDate;

    @Pattern(regexp = TaskCoverKeys.PATTERN, message = "请选择有效的内置封面")
    private String coverKey;

    @NotNull
    @Valid
    private List<@NotNull TaskStepReq> steps;
}
