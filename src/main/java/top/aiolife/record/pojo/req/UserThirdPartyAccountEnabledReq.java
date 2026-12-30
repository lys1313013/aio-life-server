package top.aiolife.record.pojo.req;

import jakarta.validation.constraints.NotNull;
import lombok.Data;

/** 单独切换绑定状态，不提交账号和凭证。 */
@Data
public class UserThirdPartyAccountEnabledReq {
    @NotNull
    private Boolean enabled;
}
