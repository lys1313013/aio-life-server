package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 换绑只接受原邮箱验证码或当前账号绑定的微信身份。 */
public record VerifyEmailChangeReq(
        @Pattern(regexp = "[0-9]{6}") String currentCode,
        @Size(max = 256) String loginCode,
        @Pattern(regexp = "[a-f0-9]{32}") String scene,
        @Pattern(regexp = "[a-f0-9]{64}") String browserSecret) {}
