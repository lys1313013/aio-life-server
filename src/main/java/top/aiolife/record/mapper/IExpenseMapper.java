package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Constants;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.ExpenseEntity;
import top.aiolife.record.pojo.vo.ExpStaByYearVO;
import top.aiolife.record.pojo.vo.ExpensePageVO;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/10/03 21:50
 */
public interface IExpenseMapper extends BaseMapper<ExpenseEntity> {

    @Select("""
            SELECT COUNT(*) AS total, CAST(COALESCE(SUM(bookkeeping_amount), 0) AS DECIMAL(38, 2)) AS total_amount
            FROM (SELECT * FROM expense WHERE is_deleted = 0) active
            ${ew.customSqlSegment}
            """)
    ExpensePageVO summarize(@Param(Constants.WRAPPER) LambdaQueryWrapper<ExpenseEntity> filter);

    @Select("SELECT * FROM expense WHERE id = #{id} AND user_id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    ExpenseEntity lockOwned(@Param("userId") long userId, @Param("id") long id);

    @Select("""
            SELECT TO_CHAR(expense_time, 'YYYY') AS year ,sum(bookkeeping_amount) as bookkeeping_amount,expense_type_id AS type_id
            FROM expense
            WHERE user_id = #{userId} and is_deleted = 0
            GROUP BY TO_CHAR(expense_time, 'YYYY'), expense_type_id
            """)
    List<ExpStaByYearVO> statisticsByYear(long userId);

    @Select("""
            SELECT TO_CHAR(expense_time, 'YYYY') AS year, TO_CHAR(expense_time, 'MM') AS month ,sum(bookkeeping_amount) as bookkeeping_amount,expense_type_id AS type_id
            FROM expense
            WHERE user_id = #{userId} and is_deleted = 0  
            GROUP BY TO_CHAR(expense_time, 'YYYY'), TO_CHAR(expense_time, 'MM'), expense_type_id
            """)
    List<ExpStaByYearVO> statisticsByMonth(long userId);
}
