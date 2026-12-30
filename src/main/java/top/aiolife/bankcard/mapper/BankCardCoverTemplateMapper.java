package top.aiolife.bankcard.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.bankcard.pojo.dto.BankCardTemplateCover;
import top.aiolife.bankcard.pojo.entity.BankCardCoverTemplateEntity;
import top.aiolife.bankcard.pojo.query.BankCardCoverQuery;
import top.aiolife.bankcard.pojo.vo.BankCardCoverTemplateVO;
import top.aiolife.bankcard.pojo.vo.BankCardOrderVO;

@Mapper
public interface BankCardCoverTemplateMapper extends BaseMapper<BankCardCoverTemplateEntity> {
    /** 仅锁定排序数据，按主键加锁以串行化同一范围内的拖动。 */
    @Select("SELECT id,sort_order FROM bank_card_cover_template WHERE is_deleted=0 ORDER BY id FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<BankCardOrderVO> lockOrder();

    @Update(
            "UPDATE bank_card_cover_template SET sort_order=#{sortOrder},update_user=#{userId},update_time=CURRENT_TIMESTAMP WHERE id=#{id} AND is_deleted=0")
    int updateOrder(@Param("userId") long userId, @Param("id") long id, @Param("sortOrder") int sortOrder);

    String DETAIL_SELECT = """
        SELECT t.id,t.name,t.bank_id,d.dict_label AS bank_name,t.card_type,t.source_url,
          t.is_enabled,t.sort_order,f.file_key AS file_id,
          (SELECT COUNT(*) FROM bank_card c WHERE c.cover_template_id=t.id AND c.is_deleted=0) AS usage_count
        FROM bank_card_cover_template t
        LEFT JOIN sys_dict_data d ON d.id=t.bank_id
        LEFT JOIN attachment f ON f.biz_id=t.id AND f.biz_type='bank_card_template_face' AND f.is_deleted=0
        WHERE t.is_deleted=0
        """;

    @Select(DETAIL_SELECT + " ORDER BY t.sort_order,t.id")
    List<BankCardCoverTemplateVO> selectDetails();

    String PAGE_FILTER = """
        <if test="query.bankId != null"> AND t.bank_id=#{query.bankId}</if>
        <if test="query.cardType != null"> AND t.card_type=#{query.cardType}</if>
        <if test="query.isEnabled != null"> AND t.is_enabled=#{query.isEnabled}</if>
        <if test="query.keyword != null and query.keyword != ''">
          AND (LOCATE(#{query.keyword},t.name)>0 OR LOCATE(#{query.keyword},d.dict_label)>0)
        </if>
        """;

    @Select("<script>" + DETAIL_SELECT + PAGE_FILTER
            + " ORDER BY t.sort_order,t.id LIMIT #{query.pageSize} OFFSET #{offset}</script>")
    List<BankCardCoverTemplateVO> selectPage(@Param("query") BankCardCoverQuery query, @Param("offset") long offset);

    @Select("<script>SELECT COUNT(*) FROM bank_card_cover_template t "
            + "LEFT JOIN sys_dict_data d ON d.id=t.bank_id WHERE t.is_deleted=0 "
            + PAGE_FILTER + "</script>")
    long countPage(@Param("query") BankCardCoverQuery query);

    @Select(DETAIL_SELECT + " AND t.id=#{id}")
    BankCardCoverTemplateVO selectDetail(@Param("id") long id);

    @Select("""
        SELECT t.id,t.name,f.file_key AS file_id FROM bank_card_cover_template t
        JOIN attachment f ON f.biz_id=t.id AND f.biz_type='bank_card_template_face' AND f.is_deleted=0
        JOIN sys_dict_data d ON d.id=t.bank_id AND d.is_deleted=0 AND d.is_enabled=1
        JOIN sys_dict_type dt ON dt.id=d.dict_type_id AND dt.dict_type='bank' AND dt.is_deleted=0 AND dt.is_enabled=1
        WHERE t.bank_id=#{bankId} AND t.card_type=#{cardType} AND t.is_deleted=0 AND t.is_enabled=1
        ORDER BY t.sort_order,t.id
        """)
    List<BankCardCoverTemplateVO.Option> selectOptions(
            @Param("bankId") long bankId, @Param("cardType") String cardType);

    @Select("SELECT * FROM bank_card_cover_template WHERE id=#{id} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    BankCardCoverTemplateEntity lockById(@Param("id") long id);

    @Select("SELECT id FROM bank_card_cover_template WHERE bank_id=#{bankId} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<Long> lockBankReferences(@Param("bankId") long bankId);

    /** 停用模板仍回显历史引用，只有符合公开条件时才读出图片元数据。 */
    @Select("""
        <script>
        SELECT DISTINCT t.id, t.name, t.source_url, a.file_key AS file_id, o.content_hash, o.content_type
        FROM bank_card c
        JOIN bank_card_cover_template t ON t.id=c.cover_template_id AND t.is_deleted=0
        LEFT JOIN attachment a ON a.biz_id=t.id AND a.biz_type='bank_card_template_face' AND a.is_deleted=0
        LEFT JOIN sys_dict_data d ON d.id=t.bank_id
        LEFT JOIN sys_dict_type dt ON dt.id=d.dict_type_id
        LEFT JOIN storage_object o ON o.id=a.storage_object_id AND o.is_deleted=0
        """ + BankCardFileMapper.PUBLISHED_TEMPLATE + """
        WHERE c.user_id=#{userId} AND c.is_deleted=0
        <if test="cardId != null">AND c.id=#{cardId}</if>
        </script>
        """)
    List<BankCardTemplateCover> selectUsedCovers(@Param("userId") long userId, @Param("cardId") Long cardId);

    default int setEnabled(long userId, long id, int enabled) {
        return update(Wrappers.<BankCardCoverTemplateEntity>lambdaUpdate()
                .eq(BankCardCoverTemplateEntity::getId, id)
                .set(BankCardCoverTemplateEntity::getIsEnabled, enabled)
                .set(BankCardCoverTemplateEntity::getUpdateUser, userId)
                .set(BankCardCoverTemplateEntity::getUpdateTime, LocalDateTime.now()));
    }

    @Update(
            "UPDATE bank_card_cover_template SET is_deleted=1,update_user=#{userId},update_time=CURRENT_TIMESTAMP WHERE id=#{id} AND is_deleted=0")
    int softDelete(@Param("userId") long userId, @Param("id") long id);
}
