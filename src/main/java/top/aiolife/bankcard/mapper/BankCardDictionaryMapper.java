package top.aiolife.bankcard.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.bankcard.pojo.vo.BankCardVO;

/** 系统银行字典查询及共享行锁。 */
@Mapper
public interface BankCardDictionaryMapper {
    String BANK_SELECT = """
        SELECT d.id, d.dict_label AS name, d.dict_value AS code,
               CASE WHEN d.is_enabled=1 AND t.is_enabled=1 THEN 1 ELSE 0 END AS is_enabled
        FROM sys_dict_data d JOIN sys_dict_type t ON t.id=d.dict_type_id
        WHERE t.dict_type='bank' AND t.is_deleted=0 AND d.is_deleted=0
        """;

    @Select(BANK_SELECT + " ORDER BY d.sort_order NULLS FIRST,d.id")
    List<BankCardVO.Bank> selectBanks();

    @Select(BANK_SELECT + " AND d.id=#{bankId}")
    BankCardVO.Bank selectBank(@Param("bankId") long bankId);

    @Select("SELECT id FROM sys_user WHERE id=#{userId} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockUser(@Param("userId") long userId);

    @Select("SELECT id FROM sys_dict_type WHERE id=#{typeId} FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockType(@Param("typeId") long typeId);

    @Select("SELECT dict_type_id FROM sys_dict_data WHERE id=#{bankId} AND is_deleted=0")
    Long selectTypeId(@Param("bankId") long bankId);

    @Select("SELECT dict_type FROM sys_dict_type WHERE id=#{typeId}")
    String selectType(@Param("typeId") long typeId);

    @Select(
            "SELECT t.id FROM sys_dict_type t JOIN sys_dict_data d ON d.dict_type_id=t.id WHERE d.id=#{bankId} AND t.dict_type='bank' AND t.is_deleted=0 AND d.is_deleted=0")
    Long selectBankTypeId(@Param("bankId") long bankId);

    @Select(
            "SELECT (d.is_enabled=1 AND t.is_enabled=1) FROM sys_dict_data d JOIN sys_dict_type t ON t.id=d.dict_type_id WHERE d.id=#{bankId} AND t.dict_type='bank' AND d.is_deleted=0 AND t.is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Boolean lockBankEnabled(@Param("bankId") long bankId);

    @Select(
            "SELECT COUNT(*) FROM sys_dict_data d JOIN sys_dict_type t ON t.id=d.dict_type_id WHERE d.id=#{bankId} AND t.dict_type='bank' AND d.is_deleted=0 AND t.is_deleted=0 AND d.is_enabled=1 AND t.is_enabled=1")
    long countEnabledBank(@Param("bankId") long bankId);

    @Select("SELECT id FROM sys_dict_type WHERE dict_type='bank' AND is_deleted=0 ORDER BY id")
    List<Long> selectBankTypeIds();
}
