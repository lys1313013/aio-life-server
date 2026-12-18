package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 绑定或换绑邮箱，验证码保留前导零。 */
public record BindEmailReq(@NotBlank @Email @Size(max = 254) String email,
                           @NotBlank @Pattern(regexp = "[0-9]{6}") String code,
                           @Pattern(regexp = "[a-f0-9]{32}") String verificationTicket) {}
