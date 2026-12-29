package top.aiolife.record.service;

import com.baomidou.mybatisplus.extension.service.IService;
import java.util.List;
import top.aiolife.core.pojo.req.ItemMoveReq;
import top.aiolife.core.resq.PageResp;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.pojo.query.DeviceFilterQuery;
import top.aiolife.record.pojo.query.DeviceQuery;
import top.aiolife.record.pojo.req.DeviceUpdateReq;
import top.aiolife.record.pojo.vo.DeviceStatisticsVO;

/**
 * 设备服务
 *
 * @author Lys
 * @date 2025/04/04 19:21
 */
public interface IDeviceService extends IService<DeviceEntity> {

    /** 当前用户的设备分页，固定优先，未手动排序时按购买日期倒序、空值在后。 */
    PageResp<DeviceEntity> pageForUser(long userId, DeviceQuery condition, int page, int pageSize);

    /** 返回本人的全部和分类统计，保留筛选前的分类集合。 */
    List<DeviceStatisticsVO> statisticsForUser(long userId, DeviceFilterQuery condition);

    /** 新增设备，用户归属和审计字段由服务端设置。 */
    boolean createForUser(long userId, DeviceEntity entity);

    /** 仅更新当前用户拥有的设备，不允许修改归属。 */
    boolean updateForUser(long userId, long id, DeviceUpdateReq request);

    /** 查询当前用户的设备，不存在时返回 null。 */
    DeviceEntity getOwnedOrNull(long userId, long id);

    /** 在用户的设备列表内移动单条记录。 */
    List<String> move(long userId, ItemMoveReq request);
}
