package top.aiolife.sso.pojo.vo;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/04 17:48
 */
@Getter
@Setter
public class UserLoginVO {
    private Long id;
    private String realName;
    private List<String> roles;
    private String username;
    private String accessToken;
}
