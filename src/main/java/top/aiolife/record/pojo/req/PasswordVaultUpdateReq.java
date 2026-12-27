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
     * 密码密文。由前端使用 AES-256-GCM 加密后上传，库密钥由主密码派生密钥保护；
     * 后端仅透传存储，不接触明文与密钥，不保证也无法提供机密性
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String password;

    /** 仅修改密码时必传，值为打开详情时的密码密文。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private String previousPassword;

    /**
     * 修改密码或备注时必传，使用原记录标识，不允许更新。
     */
    @JsonSetter(nulls = Nulls.FAIL)
    private String salt;

    /**
     * 备注密文。加密方式同 password 字段
     */
    private String remark;

    /** 仅修改或清空备注时必传，值为打开详情时的备注密文，原无备注显式传 null。 */
    private String previousRemark;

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

    public void setPreviousRemark(String value) {
        this.previousRemark = provided("previousRemark", value);
    }
}
