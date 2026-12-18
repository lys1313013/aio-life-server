package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 首次绑定验证本人身份，换绑必须持有原邮箱或微信验证后签发的短期凭证。 */
public record EmailBindingCodeReq(
        @NotBlank @Email @Size(max = 254) String email,
        @Size(max = 200) String password,
        @Size(max = 256) String loginCode,
        @Pattern(regexp = "[a-f0-9]{32}") String scene,
        @Pattern(regexp = "[a-f0-9]{64}") String browserSecret,
        @Pattern(regexp = "[a-f0-9]{32}") String verificationTicket) {}
