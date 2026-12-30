package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 注册请求参数
 *
 * @author Lys
 * @date 2026/03/01
 */
@Data
public class RegisterReq {

    /** 必须明确同意本次注册展示的协议版本。 */
    @NotNull
    @AssertTrue
    private Boolean agreedPolicy;

    @NotBlank
    private String policyVersion;

    /**
     * 用户名
     */
    private String username;

    /**
     * 密码
     */
    private String password;

    /**
     * 邮箱
     */
    @Size(max = 254)
    private String email;

    /**
     * 验证码
     */
    private String code;
}
