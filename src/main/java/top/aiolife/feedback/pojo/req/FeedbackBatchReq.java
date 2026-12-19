package top.aiolife.feedback.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;

import java.util.List;

/**
 * 批量操作请求（管理员）
 *
 * @author Ethan
 * @date 2026/07/19
 */
@Getter
@Setter
public class FeedbackBatchReq {

    /**
     * 反馈 ID 列表
     */
    @NotEmpty
    private List<@NotNull Long> idList;

    /**
     * 动作：CLOSE
     */
    @NotBlank
    private String action;
}
