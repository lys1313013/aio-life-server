package top.aiolife.system.pojo.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Data;

/**
 * 快捷导航整块保存请求体
 *
 * <p>items 允许为空数组（= 清空当前端），两端合计不允许超过 15 项。校验由 Service 层负责。</p>
 *
 * @author Ethan
 * @date 2026/06/05
 */
@Data
public class QuickNavSaveReq {

    @NotNull
    @Valid
    private List<@NotNull Item> items;

    @Data
    @Schema(name = "QuickNavSaveReqItem")
    public static class Item {

        @NotNull
        private Long menuId;

        @NotNull
        private Integer sortOrder;

        @NotNull
        @Min(0)
        @Max(1)
        private Integer isEnabled;
    }
}
