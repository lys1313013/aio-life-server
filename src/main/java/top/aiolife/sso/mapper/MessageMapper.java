package top.aiolife.sso.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.sso.pojo.entity.MessageEntity;
import top.aiolife.sso.pojo.vo.MessageConversationVO;

@Mapper
public interface MessageMapper extends BaseMapper<MessageEntity> {
    /** 同一条更新基于行内当前值计算双方标记，最后一位参与人删除时才全局软删。 */
    String HIDE_FOR_PARTICIPANT = """
        UPDATE message
        SET sender_hidden = CASE WHEN sender_id = #{userId} THEN 1 ELSE sender_hidden END,
            receiver_hidden = CASE WHEN receiver_id = #{userId} THEN 1 ELSE receiver_hidden END,
            is_deleted = CASE WHEN (sender_id IS NULL OR sender_id = #{userId} OR sender_hidden = 1)
                               AND (receiver_id = #{userId} OR receiver_hidden = 1) THEN 1 ELSE 0 END,
            update_user = #{userId}, update_time = CURRENT_TIMESTAMP
        WHERE is_deleted = 0 AND ((sender_id = #{userId} AND sender_hidden = 0)
                               OR (receiver_id = #{userId} AND receiver_hidden = 0))
        """;

    @Update(HIDE_FOR_PARTICIPANT + " AND id = #{id}")
    int hideMessage(@Param("userId") long userId, @Param("id") long id);

    @Update(HIDE_FOR_PARTICIPANT + """
        AND type = 1 AND ((sender_id = #{userId} AND receiver_id = #{peer})
                       OR (receiver_id = #{userId} AND sender_id = #{peer}))
        """)
    int hideConversation(@Param("userId") long userId, @Param("peer") long peer);

    @Update(HIDE_FOR_PARTICIPANT + " AND type = 0 AND receiver_id = #{userId}")
    int hideSystemMessages(@Param("userId") long userId);

    /** 已软删的周报也算已投递，防止补跑恢复用户主动删除的消息。 */
    @Select("""
        SELECT u.id FROM sys_user u
        WHERE u.id > #{afterId} AND u.is_deleted = 0 AND u.erasure_requested_at IS NULL
          AND NOT EXISTS (SELECT 1 FROM message m WHERE m.receiver_id = u.id AND m.weekly_start = #{start})
        ORDER BY u.id LIMIT 100
        """)
    List<Long> weeklyRecipients(long afterId, LocalDate start);

    /** 锁住仍有效的接收账号，同步账号注销清理与消息入库。 */
    @Insert("""
        INSERT INTO message (id, receiver_id, type, title, content, weekly_start, weekly_snapshot, create_time, update_time)
        SELECT #{id}, u.id, 0, #{title}, #{content}, #{weeklyStart}, CAST(#{weeklySnapshot} AS jsonb),
               #{createTime}, #{createTime}
        FROM (SELECT id FROM sys_user WHERE id = #{receiverId} AND is_deleted = 0
              AND erasure_requested_at IS NULL FOR UPDATE) u
        ON CONFLICT (receiver_id, weekly_start) WHERE weekly_start IS NOT NULL DO NOTHING
        """)
    int deliverWeekly(MessageEntity message);

    @Select("""
        <script>
        SELECT id, weekly_snapshot FROM message
        WHERE receiver_id = #{userId} AND receiver_hidden = 0 AND type = 0 AND is_deleted = 0 AND weekly_start IS NOT NULL
          AND id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
        </script>
        """)
    List<MessageEntity> weeklySnapshots(long userId, List<Long> ids);

    @Select("""
        WITH visible AS (
            SELECT m.id, m.create_time, m.is_read, m.receiver_id,
                   CASE WHEN m.type = 0 THEN 'system'
                        WHEN m.sender_id = #{userId} THEN CAST(m.receiver_id AS varchar)
                        ELSE CAST(m.sender_id AS varchar) END AS peer
            FROM message m
            WHERE m.is_deleted = 0 AND ((m.sender_id = #{userId} AND m.sender_hidden = 0)
                                      OR (m.receiver_id = #{userId} AND m.receiver_hidden = 0))
        ), ranked AS (
            SELECT id, create_time, peer,
                   ROW_NUMBER() OVER (PARTITION BY peer ORDER BY id DESC) AS row_num,
                   SUM(CASE WHEN receiver_id = #{userId} AND is_read = 0 THEN 1 ELSE 0 END)
                       OVER (PARTITION BY peer) AS unread_count
            FROM visible WHERE peer IS NOT NULL
        ), page AS (
            SELECT * FROM ranked WHERE row_num = 1
            ORDER BY id DESC LIMIT #{limit} OFFSET #{offset}
        )
        SELECT p.peer AS user_id, u.nickname AS username, LEFT(m.content, 180) AS last_message,
               p.create_time AS time, p.unread_count, o.content_hash AS avatar_hash, o.content_type AS avatar_content_type
        FROM page p JOIN message m ON m.id = p.id
        LEFT JOIN sys_user u ON u.id = CAST(NULLIF(p.peer, 'system') AS bigint) AND u.is_deleted = 0
        LEFT JOIN attachment a ON a.biz_type = 'avatar' AND a.biz_id = u.id AND a.user_id = u.id
            AND a.is_deleted = 0 AND a.is_public = 1
        LEFT JOIN storage_object o ON o.id = a.storage_object_id AND o.is_deleted = 0
        ORDER BY p.id DESC
        """)
    List<MessageConversationVO> conversations(long userId, int limit, long offset);
}
