package top.aiolife.sso.pojo.req;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** 当前账号仅用来识别过期的编辑表单，操作对象始终取自登录会话。 */
public record ChangeUsernameReq(
        @NotBlank @Size(max = 50) String currentUsername,

        @NotBlank
        @Size(max = 50, message = "登录账号最多 50 个字符")
        @Pattern(regexp = "[^\\p{Z}\\p{C}]+", message = "登录账号不能包含空白或控制字符")
        String newUsername) {}
