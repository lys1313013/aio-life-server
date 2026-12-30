package top.aiolife.sso.pojo.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.pojo.entity.IdentityEntity;

/** 一次成功的登录账号修改。仅迁入的年度次数缺少前后账号和具体时间。 */
@Getter
@Setter
@TableName("username_change_log")
public class UsernameChangeLogEntity extends IdentityEntity {
    @TableId(type = IdType.ASSIGN_ID)
    private Long id;

    private Long userId;
    private String oldUsername;
    private String newUsername;
    private Long createUser;
    private Integer changeYear;
    private LocalDateTime changeTime;

    @Override
    protected Object identityKey() {
        return id;
    }
}
