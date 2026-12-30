package top.aiolife.record.pojo.vo;

/** 各字典类型匹配展示值的条数，仅返回有匹配数据的类型。 */
public record SysDictTypeCountVO(String dictType, int count) {}
