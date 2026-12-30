package top.aiolife.record.pojo.vo;

import com.fasterxml.jackson.annotation.JsonInclude;
import lombok.Data;

/** UserThirdPartyAccountVO：仅包含接口需要返回的字段。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
public class UserThirdPartyAccountVO {

    private Long id;

    /**
     * 平台类型：github, leetcode, csdn, shanbay, duolingo, douban, weread
     */
    private String platform;

    /** 停用时保留账号和凭证，仅在绑定管理中展示。 */
    private Boolean enabled;

    /**
     * 第三方平台的用户名/账号
     */
    private String platformUsername;

    /**
     * 额外配置(JSON)
     */
    private String metaFields;
}
