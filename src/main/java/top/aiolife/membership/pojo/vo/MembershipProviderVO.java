package top.aiolife.membership.pojo.vo;

import lombok.Data;

@Data
public class MembershipProviderVO {
    private Long id;
    private String name;
    private String code;
    private String category;
    private String iconKey;
    /** 内置图标主色，未配置图标时为空。 */
    private String iconColor;

    private Integer sortOrder;
    private Integer isEnabled;
}
