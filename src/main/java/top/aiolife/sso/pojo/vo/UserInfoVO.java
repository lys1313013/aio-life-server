package top.aiolife.sso.pojo.vo;

import java.util.List;
import lombok.Getter;
import lombok.Setter;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/04 17:44
 */
@Getter
@Setter
public class UserInfoVO {
    private Long id;

    private String realName;

    private String username;

    /** 实际登录账号，保留 username 原展示契约。 */
    private String accountUsername;

    private boolean hasPassword;
    private boolean wechatBound;
    private String phoneMasked;

    private String nickname;

    /**
     * 头像url
     */
    private String avatarFileId;

    private String avatarUrl;

    /**
     * 邮件
     */
    private String email;
    /**
     * 个人简介
     */
    private String introduction;

    private List<String> roles;
}
