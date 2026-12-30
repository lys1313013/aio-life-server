package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.AttachmentEntity;

@Mapper
public interface IAttachmentMapper extends BaseMapper<AttachmentEntity> {
    String WITH_OBJECT =
            "SELECT a.*,o.file_size,o.content_type AS file_type,o.content_hash AS hash_value FROM attachment a JOIN storage_object o ON o.id=a.storage_object_id";

    @Select(WITH_OBJECT + " WHERE a.file_key=#{key} AND a.is_deleted=0 FOR UPDATE OF a")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    AttachmentEntity selectForBindingByKey(@Param("key") String key);
    /** 批量读取某用途下已绑定记录的物理对象信息，避免逐条查询。 */
    @Select("""
        <script>SELECT a.*,o.file_size,o.content_type AS file_type,o.content_hash AS hash_value FROM attachment a
        JOIN storage_object o ON o.id=a.storage_object_id
        WHERE a.is_deleted=0 AND a.biz_type=#{type} AND a.biz_id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach></script>
        """)
    List<AttachmentEntity> selectWithObjectByBiz(@Param("type") String type, @Param("ids") Collection<Long> ids);
    /** 按页加载用户附件；保留缺少物理对象的行，供服务层报告异常。 */
    @Select("""
        <script>
        SELECT a.biz_id, a.file_key, a.file_name, o.file_size, o.content_type AS file_type
        FROM attachment a
        LEFT JOIN storage_object o ON o.id = a.storage_object_id AND o.is_deleted = 0
        WHERE a.user_id = #{userId} AND a.biz_type = #{type} AND a.is_deleted = 0 AND a.biz_id IN
        <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        ORDER BY a.biz_id, a.sort_order, a.id
        </script>
        """)
    List<AttachmentEntity> selectOwnedFilesByBizIds(
            @Param("userId") long userId, @Param("type") String type, @Param("ids") Collection<Long> ids);

    /** 反馈及评论可跨作者展示，业务 ID 和所属作者必须逐对匹配。 */
    @Select("""
        <script>
        SELECT a.biz_id, a.file_key, a.file_name, o.file_size, o.content_type AS file_type
        FROM attachment a
        LEFT JOIN storage_object o ON o.id = a.storage_object_id AND o.is_deleted = 0
        WHERE a.biz_type = #{type} AND a.is_deleted = 0 AND (a.biz_id, a.user_id) IN
        <foreach collection="owners" index="id" item="owner" open="(" separator="," close=")">
          (#{id}, #{owner})
        </foreach>
        ORDER BY a.biz_id, a.sort_order, a.id
        </script>
        """)
    List<AttachmentEntity> selectFilesByOwners(@Param("type") String type, @Param("owners") Map<Long, Long> owners);

    @Select(WITH_OBJECT + " WHERE a.id=#{id} AND a.is_deleted=0")
    AttachmentEntity selectWithObject(@Param("id") Long id);

    @Select(WITH_OBJECT + " WHERE a.file_key=#{key} AND a.is_deleted=0")
    AttachmentEntity selectWithObjectByKey(@Param("key") String key);

    @Select("""
        <script>SELECT id FROM
        <choose>
          <when test="type=='feedback'">feedback</when>
          <when test="type=='feedback_comment'">feedback_comment</when>
          <when test="type=='honor_record'">honor_record</when>
          <otherwise>event_record</otherwise>
        </choose>
        WHERE id=#{bizId} AND user_id=#{owner} AND is_deleted=0 FOR UPDATE</script>
        """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockBusiness(String type, long bizId, long owner);
}
