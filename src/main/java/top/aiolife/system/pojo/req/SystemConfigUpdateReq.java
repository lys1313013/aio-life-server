package top.aiolife.system.pojo.req;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

/**
 * 系统配置更新请求
 *
 * @author Ethan
 * @date 2026/07/19
 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class SystemConfigUpdateReq extends UpdateFields {

    /**
     * 新值（JSON 或纯文本）
     */
    @Schema(
            requiredMode = Schema.RequiredMode.REQUIRED,
            nullable = true,
            description = "普通配置传 null 清空，专用配置按各自约定传完整 JSON")
    private String configValue;

    public void setConfigValue(String configValue) {
        this.configValue = provided("configValue", configValue);
    }
}
