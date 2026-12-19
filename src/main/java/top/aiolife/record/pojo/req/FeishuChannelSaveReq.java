package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import top.aiolife.core.web.UpdateFields;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.Max;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;

@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class FeishuChannelSaveReq extends UpdateFields {
    @Min(0)
    @Max(1)
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer isEnabled;
    @JsonSetter(nulls = Nulls.FAIL)
    private String appId;
    @JsonSetter(nulls = Nulls.FAIL)
    private String appSecret;
    private String openId;

    public void setOpenId(String openId) {
        this.openId = provided("openId", openId);
    }
}
