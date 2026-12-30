package top.aiolife.bankcard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.bankcard.pojo.entity.BankCardTagRelEntity;

@Mapper
public interface BankCardTagRelMapper extends BaseMapper<BankCardTagRelEntity> {
    record BoundTag(Long cardId, String id, String name, String color, Integer isEnabled) {}

    /** 保留历史停用标签，按绑定顺序展示。 */
    @Select("""
        <script>
        SELECT r.bank_card_id AS card_id, d.id, d.dict_label AS name, d.color, d.is_enabled
        FROM bank_card_tag_rel r
        JOIN user_dict_data d ON d.id=r.tag_id AND d.user_id=r.user_id
             AND d.dict_type='bank_card_tag' AND d.is_deleted=0
        WHERE r.user_id=#{userId} AND r.is_deleted=0
        <if test="cardId != null">AND r.bank_card_id=#{cardId}</if>
        ORDER BY r.id
        </script>
        """)
    List<BoundTag> selectBoundTags(@Param("userId") long userId, @Param("cardId") Long cardId);

    @Select("SELECT tag_id FROM bank_card_tag_rel WHERE bank_card_id=#{cardId} AND user_id=#{userId} AND is_deleted=0")
    List<Long> selectTagIds(@Param("cardId") long cardId, @Param("userId") long userId);

    @Update(
            "UPDATE bank_card_tag_rel SET is_deleted=1,update_user=#{userId},update_time=CURRENT_TIMESTAMP WHERE bank_card_id=#{cardId} AND user_id=#{userId} AND is_deleted=0")
    int deleteByCard(@Param("userId") long userId, @Param("cardId") long cardId);

    @Update(
            "UPDATE bank_card_tag_rel SET is_deleted=1,update_user=#{userId},update_time=CURRENT_TIMESTAMP WHERE tag_id=#{tagId} AND user_id=#{userId} AND is_deleted=0")
    int deleteByTag(@Param("userId") long userId, @Param("tagId") long tagId);
}
