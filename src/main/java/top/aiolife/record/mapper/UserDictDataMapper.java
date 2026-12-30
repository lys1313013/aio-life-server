package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.UserDictDataEntity;

/**
 * 用户字典数据 Mapper 接口
 *
 * @author Lys
 */
@Mapper
public interface UserDictDataMapper extends BaseMapper<UserDictDataEntity> {
    /** 公共字典拖动排序时按原展示顺序加锁，排除用户覆盖和已删除记录。 */
    @Select("""
            SELECT id, parent_id, sort_order FROM user_dict_data
            WHERE user_id IS NULL AND dict_type = #{dictType} AND is_deleted = 0
            ORDER BY sort_order ASC NULLS LAST, id ASC FOR UPDATE
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<UserDictDataEntity> lockPublicOrder(@Param("dictType") String dictType);

    /** 覆盖项中 NULL 代表继承基础值，显式写入以免数据库默认值把未提交的状态和字典键改成 1 和空串。 */
    @Insert("""
            INSERT INTO user_dict_data(id,user_id,template_id,dict_type,sort_order,dict_label,dict_value,
                color,icon,extra_data,is_default,is_enabled,remark,create_user,update_user,create_time,update_time)
            VALUES (#{id},#{userId},#{templateId},#{dictType},#{sortOrder},#{dictLabel},#{dictValue},
                #{color},#{icon},#{extraData},#{isDefault},#{isEnabled},#{remark},#{createUser},#{updateUser},
                #{createTime},#{updateTime})
            """)
    int insertOverride(UserDictDataEntity override);

    /** 新增引用与分类删除、停用互斥。只接受二级基础项，不允许直接引用个人覆盖行。 */
    @Select("""
            <script>
            SELECT t.id, t.parent_id
            FROM user_dict_data t JOIN user_dict_data p ON p.id = t.parent_id
            WHERE t.dict_type = 'exercise_type' AND p.dict_type = t.dict_type
              AND t.template_id IS NULL AND p.template_id IS NULL AND p.parent_id IS NULL
              AND t.is_deleted = 0 AND p.is_deleted = 0
              AND (t.user_id IS NULL OR t.user_id = #{userId})
              AND (p.user_id IS NULL OR p.user_id = t.user_id)
              AND t.id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY p.id, t.id FOR SHARE OF p, t
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<UserDictDataEntity> lockExerciseTypes(@Param("userId") long userId, @Param("ids") List<Long> ids);

    /** 先按 ID 共享锁定基础项，再读个人覆盖，避免等待并发停用后读取旧快照。 */
    @Select("""
            <script>
            SELECT id FROM user_dict_data
            WHERE is_deleted = 0 AND dict_type = 'pay_type' AND template_id IS NULL
              AND (user_id IS NULL OR user_id = #{userId})
              AND NULLIF(BTRIM(dict_label), '') IS NOT NULL
              AND id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            ORDER BY id FOR SHARE
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockPaymentIds(@Param("userId") long userId, @Param("ids") List<Long> ids);

    /** 公共项取本人的覆盖状态，未设置状态的字典遵循业务列表的启用规则。 */
    @Select("""
            <script>
            SELECT COUNT(*) FROM user_dict_data b
            LEFT JOIN user_dict_data o ON b.user_id IS NULL AND o.template_id = b.id
              AND o.user_id = #{userId} AND o.dict_type = b.dict_type AND o.is_deleted = 0
            WHERE b.id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
              AND COALESCE(o.is_enabled, b.is_enabled, 1) = 0
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    long countDisabledCategories(@Param("userId") long userId, @Param("ids") List<Long> ids);

    /** 软删除支出仍保留原支付方式，不能通过删除字典破坏其历史引用。 */
    @Select("SELECT CASE WHEN EXISTS (SELECT 1 FROM expense WHERE pay_type_id = #{id}) THEN 1 ELSE 0 END")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    boolean hasExpensePaymentReferences(long id);

    /** 新增引用与删除分类共用行锁，避免检查后产生孤立引用。 */
    @Select("SELECT * FROM user_dict_data WHERE id = #{id} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    UserDictDataEntity lockCategory(long id);

    @Select("""
            SELECT CASE WHEN EXISTS (SELECT 1 FROM user_dict_data WHERE parent_id = #{id} AND is_deleted = 0)
                OR EXISTS (SELECT 1 FROM household_item WHERE type_id = #{id} AND is_deleted = 0) THEN 1 ELSE 0 END
            """)
    boolean hasReferences(long id);

    /** 删除前与写入共用分类行锁，保留有效运动及其时迹明细的名称。 */
    @Select("""
            SELECT CASE WHEN EXISTS (SELECT 1 FROM user_dict_data WHERE parent_id = #{id} AND is_deleted = 0)
                OR EXISTS (SELECT 1 FROM exercise_record WHERE exercise_type_id = #{id} AND is_deleted = 0)
                THEN 1 ELSE 0 END
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    boolean hasExerciseReferences(long id);

    @Select(
            "SELECT CASE WHEN EXISTS (SELECT 1 FROM wechat_bill_rule WHERE expense_type_id=#{id} AND is_deleted=0) THEN 1 ELSE 0 END")
    boolean hasWechatBillRules(long id);
}
