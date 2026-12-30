package top.aiolife.record.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.IdentityEntity;

@Getter
@Setter
@TableName("password_vault_key")
public class PasswordVaultKeyEntity extends IdentityEntity {
    @TableId(type = IdType.INPUT)
    private Long userId;

    private String wrappedKey;

    @Override
    protected Object identityKey() {
        return userId;
    }
}
