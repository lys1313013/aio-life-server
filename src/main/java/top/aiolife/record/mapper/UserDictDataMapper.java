package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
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
    /** 覆盖项中 NULL 代表继承基础值，显式写入以免数据库默认值把未提交的状态和字典键改成 1 和空串。 */
    @Insert("""
            INSERT INTO user_dict_data(id,user_id,template_id,dict_type,sort_order,dict_label,dict_value,
                color,icon,extra_data,is_default,is_enabled,remark,create_user,update_user,create_time,update_time)
            VALUES (#{id},#{userId},#{templateId},#{dictType},#{sortOrder},#{dictLabel},#{dictValue},
                #{color},#{icon},#{extraData},#{isDefault},#{isEnabled},#{remark},#{createUser},#{updateUser},
                #{createTime},#{updateTime})
            """)
    int insertOverride(UserDictDataEntity override);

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
