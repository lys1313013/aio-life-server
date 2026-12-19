package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.WechatBillRuleEntity;
import top.aiolife.record.pojo.vo.WechatBillRuleVO;

@Mapper
public interface WechatBillRuleMapper extends BaseMapper<WechatBillRuleEntity> {
    @Select("SELECT * FROM wechat_bill_rule WHERE id=#{id} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    WechatBillRuleEntity lockById(long id);

    /** 管理员可修正指向停用项的规则。导入只使用有效公共支出类型。 */
    @Select("""
            <script>
            SELECT r.id, r.keyword, r.goods_keyword, r.transaction_type_keyword, r.expense_type_id FROM wechat_bill_rule r
            WHERE r.is_deleted=0
            <if test="!admin">
            AND EXISTS (
              SELECT 1 FROM user_dict_data d WHERE d.id=r.expense_type_id AND d.user_id IS NULL
              AND d.template_id IS NULL AND d.dict_type='exp_type' AND d.is_deleted=0
              AND d.is_enabled IS DISTINCT FROM 0)
            </if>
            ORDER BY num_nonnulls(NULLIF(r.keyword, ''), NULLIF(r.goods_keyword, ''),
                                  NULLIF(r.transaction_type_keyword, '')) DESC,
                     char_length(r.keyword || r.goods_keyword || r.transaction_type_keyword) DESC, r.id
            </script>
            """)
    List<WechatBillRuleVO> listRules(boolean admin);

    @Update("""
            UPDATE wechat_bill_rule SET is_deleted=1, update_user=#{userId}, update_time=CURRENT_TIMESTAMP
            WHERE id=#{id} AND is_deleted=0
            """)
    int softDelete(long id, long userId);
}
