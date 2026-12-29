package top.aiolife.system.pojo.entity;

import com.baomidou.mybatisplus.annotation.FieldStrategy;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.core.pojo.entity.BaseEntity;

import java.util.List;

/**
 * 系统菜单实体
 *
 * @author Ethan
 * @date 2026/04/19
 */
@Getter
@Setter
@TableName(value = "sys_menu", autoResultMap = true)
public class SysMenuEntity extends BaseEntity {

    private Long parentId;

    private String name;

    private String path;

    /** 功能搜索关键词，空数组表示未配置别名。 */
    @TableField(typeHandler = StringListJsonTypeHandler.class)
    private List<String> searchKeywords;

    /** 图标颜色，六位十六进制；为空时使用默认颜色。 */
    @TableField(updateStrategy = FieldStrategy.ALWAYS)
    private String iconColor;

    private String component;

    private String redirect;

    private String meta;

    private String roles;

    private Integer sortOrder;

    /** 菜单展示端位掩码：1=Web，2=移动端，3=两端，0=均不展示；不改变访问权限。 */
    private Integer visibleClients;
}

