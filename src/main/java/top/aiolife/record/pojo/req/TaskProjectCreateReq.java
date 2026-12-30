package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;

/** 创建任务项目。 */
@Data
public class TaskProjectCreateReq {
    @NotBlank
    @Size(max = 40)
    private String name;

    @NotBlank
    @Pattern(regexp = "panels-top-left|tent-tree|book-open|heart-pulse|plane|house|camera|palette")
    private String icon;

    @NotBlank
    @Pattern(regexp = "#[0-9a-fA-F]{6}")
    private String color;

    @Pattern(regexp = TaskCoverKeys.PATTERN, message = "请选择有效的内置封面")
    private String coverKey;
}
