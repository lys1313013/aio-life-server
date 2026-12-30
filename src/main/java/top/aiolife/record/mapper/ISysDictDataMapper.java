package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import java.util.List;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.SysDictDataEntity;
import top.aiolife.record.pojo.query.SysDictTypeQuery;
import top.aiolife.record.pojo.vo.SysDictTypeCountVO;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/05 23:16
 */
public interface ISysDictDataMapper extends BaseMapper<SysDictDataEntity> {
    String MATCHING_LABEL = """
            FROM sys_dict_data d
            LEFT JOIN sys_dict_type t ON t.id = d.dict_type_id AND t.is_deleted = 0
            WHERE d.is_deleted = 0
            <if test="q != null and q.dictLabel != null and q.dictLabel != ''">
                AND d.dict_label ILIKE CONCAT('%', CAST(#{q.dictLabel} AS text), '%')
            </if>
            """;

    @Select("""
            <script>
            SELECT t.dict_type, CAST(COUNT(*) AS INTEGER) AS count
            """ + MATCHING_LABEL + """
            AND NULLIF(t.dict_type, '') IS NOT NULL
            GROUP BY t.dict_type
            </script>
            """)
    List<SysDictTypeCountVO> countByType(@Param("q") SysDictTypeQuery condition);

    @Select("""
            <script>
            SELECT d.*, t.dict_type, t.dict_name
            """ + MATCHING_LABEL + """
            <if test="q != null and q.dictType != null and q.dictType != ''">
                AND t.dict_type = #{q.dictType}
            </if>
            ORDER BY
            <if test="q != null and q.sortField != null">
                <choose>
                    <when test="q.sortField == 'dictLabel'">d.dict_label</when>
                    <when test="q.sortField == 'dictValue'">d.dict_value</when>
                    <when test="q.sortField == 'dictType'">t.dict_type</when>
                    <when test="q.sortField == 'dictName'">t.dict_name</when>
                    <when test="q.sortField == 'sortOrder'">d.sort_order</when>
                    <when test="q.sortField == 'isEnabled'">d.is_enabled</when>
                    <when test="q.sortField == 'remark'">d.remark</when>
                    <when test="q.sortField == 'updateTime'">d.update_time</when>
                </choose>
                <choose><when test="q.descending">DESC NULLS LAST</when><otherwise>ASC NULLS FIRST</otherwise></choose>,
            </if>
            d.dict_type_id ASC NULLS FIRST, d.sort_order ASC NULLS FIRST, d.id ASC
            </script>
            """)
    Page<SysDictDataEntity> pageWithType(Page<SysDictDataEntity> page, @Param("q") SysDictTypeQuery condition);
}
