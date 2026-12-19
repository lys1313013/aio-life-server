package top.aiolife.sso.pojo.req;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import lombok.Data;
import lombok.EqualsAndHashCode;

/** 管理员编辑用户，共享个人资料的更新语义。 */
@Data
@JsonInclude(JsonInclude.Include.NON_NULL)
@EqualsAndHashCode(callSuper = true)
public class UserUpdateReq extends UpdateUserReq {
    @NotNull
    private Long id;

    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 50)
    @Pattern(regexp = "(?s).*\\S.*", message = "用户名不能为空")
    private String username;

    @Size(max = 254)
    private String email;

    @JsonSetter(nulls = Nulls.FAIL)
    @Size(max = 50)
    @Pattern(regexp = "(?s).*\\S.*", message = "角色不能为空")
    private String role;

    public void setEmail(String email) {
        this.email = provided("email", email);
    }
}
