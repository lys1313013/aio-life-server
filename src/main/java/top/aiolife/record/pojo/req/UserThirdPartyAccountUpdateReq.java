package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotNull;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** UserThirdPartyAccountUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserThirdPartyAccountUpdateReq extends UpdateFields {

    @NotNull
    private Long id;

    /**
     * 平台类型：github, leetcode, csdn, shanbay, duolingo, douban, weread
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String platform;

    /**
     * 第三方平台的用户名/账号
     */
    private String platformUsername;

    /**
     * 省略保留令牌，传 null 清除可选令牌。微信读书、扇贝需要通过解绑操作移除。
     */
    private String accessToken;

    /**
     * 额外配置(JSON)
     */
    private String metaFields;

    public void setPlatformUsername(String value) {
        this.platformUsername = provided("platformUsername", value);
    }

    public void setAccessToken(String value) {
        this.accessToken = provided("accessToken", value);
    }

    public void setMetaFields(String value) {
        this.metaFields = provided("metaFields", value);
    }
}
