package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.IncomeEntity;
import top.aiolife.record.pojo.vo.IncStaByYearVO;
import top.aiolife.record.pojo.vo.IncomePageVO;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/09/14 21:09
 */
public interface IIncomeMapper extends BaseMapper<IncomeEntity> {

    @Select("""
            SELECT COUNT(*) AS total, CAST(COALESCE(SUM(gross_amount), 0) AS DECIMAL(38, 2)) AS total_amount
            FROM (SELECT * FROM income WHERE is_deleted = 0) active
            ${ew.customSqlSegment}
            """)
    IncomePageVO summarize(@Param(Constants.WRAPPER) LambdaQueryWrapper<IncomeEntity> filter);

    @Select("""
            SELECT TO_CHAR(income_date, 'YYYY') AS year ,sum(gross_amount) as gross_amount,income_type_id as type_id
            FROM income where user_id = #{userId} and is_deleted = 0
            GROUP BY TO_CHAR(income_date, 'YYYY'), income_type_id
            """)
    List<IncStaByYearVO> statisticsByYear(long userId);

    @Select("""
            SELECT TO_CHAR(income_date, 'YYYY') AS year, TO_CHAR(income_date, 'MM') AS month ,sum(gross_amount) as gross_amount,income_type_id as type_id
            FROM income where user_id = #{userId} and is_deleted = 0  
            GROUP BY TO_CHAR(income_date, 'YYYY'), TO_CHAR(income_date, 'MM'), income_type_id
            """)
    List<IncStaByYearVO> statisticsByMonth(long userId);
}