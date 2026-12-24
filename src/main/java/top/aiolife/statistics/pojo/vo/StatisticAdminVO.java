package top.aiolife.statistics.pojo.vo;


/** 管理员看到的编辑版本和发布状态。 */
public record StatisticAdminVO(
        Long id, int revision, boolean published, boolean changed, StatisticDefinitionVO definition) {}
