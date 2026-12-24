package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.BaseEntity;

/**
 * 密码库实体
 *
 * @author Lys
 * @date 2026/04/28
 */
@Getter
@Setter
@TableName("password_vault")
public class PasswordVaultEntity extends BaseEntity {

    /**
     * 用户ID
     */
    private Long userId;

    /**
     * 标题
     */
    private String title;

    /**
     * 网站/应用名
     */
    private String website;

    /**
     * 分类：工作/生活/金融/社交/其他
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS)
    private String category;

    /**
     * 账号（明文存储，便于列表展示）
     */
    private String username;

    /**
     * 密码密文。由前端使用 AES-256-GCM 加密后上传，库密钥由主密码派生密钥保护；
     * 后端仅透传存储，不接触明文与密钥，不保证也无法提供机密性
     */
    private String password;

    /**
     * 记录随机标识，绑定字段认证数据
     */
    private String salt;

    /**
     * 备注密文。加密方式同 password 字段
     */
    private String remark;

    /**
     * 是否收藏
     */
    @TableField(insertStrategy = FieldStrategy.ALWAYS)
    private Boolean favorite;
}
