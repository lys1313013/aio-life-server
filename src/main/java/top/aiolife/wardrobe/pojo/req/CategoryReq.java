package top.aiolife.wardrobe.pojo.req;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 服务层分类请求，路径 ID 与请求体分开接收。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class CategoryReq extends WardrobeCategorySaveReq {
    private Long id;
}
