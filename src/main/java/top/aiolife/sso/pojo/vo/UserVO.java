package top.aiolife.sso.pojo.vo;

import com.fasterxml.jackson.annotation.JsonFormat;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 用户列表展示 VO
 *
 * @author Lys
 * @date 2026/03/08
 */
@Getter
@Setter
public class UserVO {

    private Long id;

    private String username;

    private String nickname;

    private String avatarUrl;

    private String email;

    private String role;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime createTime;

    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastActiveTime;

    private Boolean isOnline;
}
