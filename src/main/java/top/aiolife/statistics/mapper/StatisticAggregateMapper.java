package top.aiolife.statistics.mapper;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.SelectProvider;

/** 仅返回当前用户的统计值，无原始业务行。 */
public interface StatisticAggregateMapper {
    record Aggregate(LocalDate day, BigDecimal amount) {}

    @SelectProvider(type = StatisticSql.class, method = "aggregate")
    @Options(timeout = 5, useCache = false)
    List<Aggregate> aggregate(@Param("plan") StatisticSql.Plan plan);
}
