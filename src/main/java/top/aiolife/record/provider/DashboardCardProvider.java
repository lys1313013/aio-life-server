package top.aiolife.record.provider;

import top.aiolife.record.pojo.vo.DashboardCardVO;

/**
 * 看板卡片提供者接口
 *
 * @author Lys
 * @date 2026/01/23 23:08
 */
public interface DashboardCardProvider {
    /**
     * 获取卡片类型唯一标识
     */
    String getType();

    /**
     * 卡片标题
     */
    String getTitle();

    /**
     * 总量标题
     */
    String getTotalTitle();

    /**
     * 获取卡片数据
     */
    DashboardCardVO getCard(long userId);

    /** 仅当天明确未完成时返回 true。无数据、未知状态或查询失败不能作为未完成。 */
    boolean isPendingToday(long userId);

    /**
     * 排序权重
     */
    default int getOrder() {
        return 0;
    }

    /**
     * 是否可见
     */
    default boolean isVisible(long userId) {
        return true;
    }
}
