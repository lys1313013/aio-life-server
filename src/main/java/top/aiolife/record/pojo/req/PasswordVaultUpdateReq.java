package top.aiolife.record.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import lombok.Data;
import lombok.EqualsAndHashCode;
import top.aiolife.core.web.UpdateFields;

/** PasswordVaultUpdateReq：仅包含接口允许写入的字段。 */
@Data
@EqualsAndHashCode(callSuper = true)
@JsonInclude(JsonInclude.Include.NON_NULL)
public class PasswordVaultUpdateReq extends UpdateFields {

    /**
     * 标题
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String title;

    /**
     * 网站/应用名
     */
    private String website;

    /**
     * 分类：工作/生活/金融/社交/其他
     */
    private String category;

    /**
     * 账号（明文存储，便于列表展示）
     */
    private String username;

    /**
     * 密码密文。由前端使用 SM4-GCM 加密后上传，密钥由用户主密码经 PBKDF2 派生；
     * 后端仅透传存储，不接触明文与密钥，不保证也无法提供机密性
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String password;

    /**
     * PBKDF2盐值，每条记录唯一（前端生成）
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String salt;

    /**
     * 备注密文。加密方式同 password 字段
     */
    private String remark;

    /**
     * 是否收藏
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private Boolean favorite;

    public void setWebsite(String value) {
        this.website = provided("website", value);
    }

    public void setCategory(String value) {
        this.category = provided("category", value);
    }

    public void setUsername(String value) {
        this.username = provided("username", value);
    }

    public void setRemark(String value) {
        this.remark = provided("remark", value);
    }
}
