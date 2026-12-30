package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.PasswordVaultEntity;

/**
 * 密码库Mapper
 *
 * @author Lys
 * @date 2026/04/28
 */
@Mapper
public interface IPasswordVaultMapper extends BaseMapper<PasswordVaultEntity> {
    /** 初始化与写入按用户串行，空库也有稳定的锁。 */
    @Select("SELECT id FROM sys_user WHERE id=#{userId} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockOwner(@Param("userId") long userId);

    /** 在用户锁内核对新增重试。已删除记录也不能由迟到的重试重新创建。 */
    @Select("""
            SELECT title, website, category, username, password, remark, favorite, is_deleted
            FROM password_vault WHERE user_id = #{userId} AND salt = #{salt} LIMIT 1
            """)
    PasswordVaultEntity findCreation(@Param("userId") long userId, @Param("salt") String salt);

    /** 初始化前必须确认库为空，计入逻辑删除行。 */
    @Select("SELECT COUNT(*) FROM password_vault WHERE user_id=#{userId}")
    long countAll(@Param("userId") long userId);
}
