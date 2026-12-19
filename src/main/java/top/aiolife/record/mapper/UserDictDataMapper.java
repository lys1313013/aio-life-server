package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.UserDictDataEntity;

/**
 * 用户字典数据 Mapper 接口
 *
 * @author Lys
 */
@Mapper
public interface UserDictDataMapper extends BaseMapper<UserDictDataEntity> {
    /** 新增引用与删除分类共用行锁，避免检查后产生孤立引用。 */
    @Select("SELECT * FROM user_dict_data WHERE id = #{id} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    UserDictDataEntity lockCategory(long id);

    @Select("""
            SELECT CASE WHEN EXISTS (SELECT 1 FROM user_dict_data WHERE parent_id = #{id} AND is_deleted = 0)
                OR EXISTS (SELECT 1 FROM household_item WHERE type_id = #{id} AND is_deleted = 0) THEN 1 ELSE 0 END
            """)
    boolean hasReferences(long id);

    @Select("SELECT CASE WHEN EXISTS (SELECT 1 FROM wechat_bill_rule WHERE expense_type_id=#{id} AND is_deleted=0) THEN 1 ELSE 0 END")
    boolean hasWechatBillRules(long id);

}
