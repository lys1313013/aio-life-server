package top.aiolife.record.pojo.vo;

import java.util.List;
import tools.jackson.databind.annotation.JsonSerialize;
import top.aiolife.core.json.CountSerializer;

/** 首页附带匹配展示值的各类型数量，后续页只更新列表。 */
public record SysDictDataPageVO(
        List<SysDictDataRecordVO> items,
        @JsonSerialize(using = CountSerializer.class) Long total,
        List<SysDictTypeCountVO> typeCounts) {}
