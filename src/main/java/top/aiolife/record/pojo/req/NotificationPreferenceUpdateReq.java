package top.aiolife.record.pojo.req;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import java.util.List;
import lombok.Data;

@Data
public class NotificationPreferenceUpdateReq {
    /** 空数组恢复默认，非空时只更新列出的业务和渠道。 */
    @NotNull
    @Valid
    private List<@NotNull Item> items;

    @Data
    @Schema(name = "NotificationPreferenceUpdateReqItem")
    public static class Item {
        @NotBlank
        private String bizType;

        @NotBlank
        private String channel;

        @NotNull
        @Min(0)
        @Max(1)
        private Integer isEnabled;
    }
}
