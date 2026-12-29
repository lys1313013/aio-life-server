package top.aiolife.wardrobe.service;

import com.baomidou.mybatisplus.extension.service.IService;
import java.util.List;
import java.util.Map;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;
import top.aiolife.wardrobe.pojo.query.WardrobeItemQuery;
import top.aiolife.wardrobe.pojo.req.WardrobeItemReq;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemPageVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeItemVO;
import top.aiolife.wardrobe.pojo.vo.WardrobeStatsVO;

/**
 * 衣柜衣物 Service
 */
public interface IWardrobeItemService extends IService<WardrobeItemEntity> {

    /**
     * 保存衣物
     */
    void saveItem(Long userId, WardrobeItemReq req);

    /**
     * 更新衣物
     */
    void updateItem(Long userId, WardrobeItemReq req);

    /** 作废编辑页放弃的未绑定照片。 */
    void discardPhoto(long userId, String fileId);

    /**
     * 删除衣物
     */
    void removeItem(Long id, Long userId);

    /**
     * 获取衣物详情
     */
    WardrobeItemVO getItem(Long id, Long userId);

    /** 按搭配中的衣物 ID 批量读取本人有效衣物和照片。 */
    Map<Long, WardrobeItemVO> outfitItems(Long userId, List<Long> itemIds);

    /**
     * 查询衣物列表
     */
    WardrobeItemPageVO listItems(Long userId, WardrobeItemQuery query);

    /**
     * 获取统计数据
     */
    WardrobeStatsVO getStats(Long userId);

    /** 在用户的衣物列表内移动单条记录。 */
    List<String> move(long userId, ItemMoveReq request);
}
