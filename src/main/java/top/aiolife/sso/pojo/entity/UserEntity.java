package top.aiolife.sso.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableLogic;
import com.baomidou.mybatisplus.annotation.TableName;
import com.fasterxml.jackson.annotation.JsonFormat;
import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonProperty;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.AuditEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/4/3
 */
@Getter
@Setter
@TableName("sys_user")
public class UserEntity extends AuditEntity {

    /** 最近一次注册协议同意版本和时间，不向普通用户资料接口暴露。 */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String policyVersion;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private LocalDateTime policyAcceptedAt;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private LocalDateTime erasureRequestedAt;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private LocalDateTime erasureRetryAt;

    /**
     * 主键
     */
    private Long id;

    /** 登录账号只允许显式更新，防止改密等操作将先前读取的账号写回。 */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String username;

    /** 内部扩展属性按节点读写，禁止通过资料、管理表单或实体批量保存。 */
    @JsonIgnore
    @TableField(select = false, insertStrategy = FieldStrategy.NEVER, updateStrategy = FieldStrategy.NEVER)
    private String extraData;

    /**
     * 登录密码 bcrypt 哈希，包含随机盐与计算成本
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String password;

    /**
     * 二级密码 bcrypt 哈希，包含随机盐与计算成本
     */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String secondaryPassword;

    /**
     * 昵称
     */
    private String nickname;

    /**
     * 邮箱
     */
    @TableField(updateStrategy = FieldStrategy.NEVER)
    private String email;

    /** 国际电话区号，不含 +；与 phone 同时为空或同时有值。 */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String phoneCountryCode;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String phone;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private LocalDateTime phoneVerifiedAt;

    /** 仅对应服务端配置的一个微信小程序，不作为跨应用身份。 */
    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String wechatOpenid;

    @JsonProperty(access = JsonProperty.Access.WRITE_ONLY)
    private String wechatUnionid;

    /**
     * 角色类型
     */
    private String role;

    /**
     * 个人简介
     */
    private String introduction;

    /**
     * 是否删除
     */
    @TableLogic
    private Integer isDeleted;

    /**
     * 最后活跃时间
     */
    @TableField("last_active_at")
    @JsonFormat(pattern = "yyyy-MM-dd HH:mm:ss")
    private LocalDateTime lastActiveTime;

    @Override
    protected Object identityKey() {
        return id;
    }
}
