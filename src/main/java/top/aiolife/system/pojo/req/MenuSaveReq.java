package top.aiolife.system.pojo.req;

import com.fasterxml.jackson.annotation.JsonSetter;
import com.fasterxml.jackson.annotation.Nulls;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.Setter;
import top.aiolife.core.web.UpdateFields;

import java.util.List;
import java.util.Map;

/**
 * 系统菜单保存请求体
 *
 * @author Ethan
 * @date 2026/04/19
 */
@Getter
@EqualsAndHashCode(callSuper = true)
@Setter
public class MenuSaveReq extends UpdateFields {

    private Long parentId;

    @JsonSetter(nulls = Nulls.FAIL)
    private String name;

    @JsonSetter(nulls = Nulls.FAIL)
    private String path;

    /** 功能搜索关键词，空数组表示未配置别名。 */
    @JsonSetter(nulls = Nulls.FAIL, contentNulls = Nulls.FAIL)
    private List<String> searchKeywords;

    /** 图标颜色，六位十六进制；为空时使用默认颜色。 */
    private String iconColor;

    private String component;

    private String redirect;

    private Map<String, Object> meta;

    private String roles;

    @JsonSetter(nulls = Nulls.FAIL)
    private Integer sortOrder;

    /** 菜单展示端位掩码：1=Web，2=移动端，3=两端，0=均不展示。 */
    @JsonSetter(nulls = Nulls.FAIL)
    private Integer visibleClients;

    public void setParentId(Long parentId) {
        this.parentId = provided("parentId", parentId);
    }

    public void setComponent(String component) {
        this.component = provided("component", component);
    }

    public void setRedirect(String redirect) {
        this.redirect = provided("redirect", redirect);
    }

    public void setRoles(String roles) {
        this.roles = provided("roles", roles);
    }

    public void setMeta(Map<String, Object> meta) {
        this.meta = provided("meta", meta);
    }

    public void setIconColor(String iconColor) {
        this.iconColor = provided("iconColor", iconColor);
    }
}
