package top.aiolife.wardrobe.pojo.req;

import lombok.Data;
import lombok.EqualsAndHashCode;

/** 服务层衣物请求，路径 ID 与请求体分开接收。 */
@Data
@EqualsAndHashCode(callSuper = true)
public class WardrobeItemReq extends WardrobeItemSaveReq {
    private Long id;
}
