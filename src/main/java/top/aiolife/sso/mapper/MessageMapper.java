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

    /** 两个方向分别沿 (收发双方, id) 索引限量读取，只需合并至多两页。自发消息只取一次。 */
    @Select("""
        <script>
        SELECT history.* FROM (
            SELECT DISTINCT sender, receiver
            FROM (VALUES (#{userId}, #{peer}), (#{peer}, #{userId})) pairs(sender, receiver)
        ) directions
        CROSS JOIN LATERAL (
            SELECT id, sender_id, receiver_id, title, content, type, is_read, create_time
            FROM message
            WHERE sender_id = directions.sender AND receiver_id = directions.receiver
              AND type = 1 AND is_deleted = 0
              AND ((sender_id = #{userId} AND sender_hidden = 0)
                OR (receiver_id = #{userId} AND receiver_hidden = 0))
              <if test="beforeId != null">AND id &lt; #{beforeId}</if>
              <if test="afterId != null">AND id > #{afterId}</if>
            ORDER BY id <if test="afterId == null">DESC</if> LIMIT #{limit}
        ) history
        ORDER BY history.id <if test="afterId == null">DESC</if> LIMIT #{limit}
        </script>
        """)
    List<MessageEntity> privateHistory(long userId, long peer, Long beforeId, Long afterId, int limit);

    /** 用数字对方 ID 分组，系统通知的 peer 为空。只为当前页读取正文和公开头像。 */
    @Select("""
        <script>
        WITH grouped AS (
            SELECT CASE WHEN sender_id = #{userId} THEN receiver_id ELSE sender_id END AS peer,
                   MAX(id) AS id,
                   COUNT(*) FILTER (WHERE receiver_id = #{userId} AND receiver_hidden = 0 AND is_read = 0) AS unread_count
            FROM message
            WHERE is_deleted = 0 AND ((sender_id = #{userId} AND sender_hidden = 0)
                                  OR (receiver_id = #{userId} AND receiver_hidden = 0))
            GROUP BY 1
        ), page AS (
            SELECT g.*, u.nickname, u.id AS profile_id
            FROM grouped g
            LEFT JOIN sys_user u ON u.id = g.peer AND u.is_deleted = 0
            <where>
                <if test="unreadOnly">AND g.unread_count > 0</if>
                <if test="keyword != ''">
                    AND (strpos(CAST(g.peer AS text), #{keyword}) > 0
                        OR strpos(lower(CASE WHEN g.peer IS NULL THEN '系统通知' ELSE u.nickname END),
                                  lower(#{keyword})) > 0)
                </if>
            </where>
            ORDER BY g.id DESC LIMIT #{limit} OFFSET #{offset}
        )
        SELECT COALESCE(CAST(p.peer AS text), 'system') AS user_id, p.nickname AS username,
               m.id AS last_message_id,
               LEFT(CASE WHEN m.weekly_start IS NOT NULL OR COALESCE(m.content, '') = '' THEN m.title
                         WHEN m.type = 0 AND m.title NOT IN ('', '系统通知', m.content)
                             THEN m.title || ' · ' || m.content
                         ELSE m.content END, 180) AS last_message,
               m.create_time AS time, p.unread_count,
               avatar.content_hash AS avatar_hash, avatar.content_type AS avatar_content_type
        FROM page p JOIN message m ON m.id = p.id
        LEFT JOIN LATERAL (
            SELECT o.content_hash, o.content_type
            FROM attachment a JOIN storage_object o ON o.id = a.storage_object_id AND o.is_deleted = 0
            WHERE a.biz_type = 'avatar' AND a.biz_id = p.profile_id AND a.user_id = p.profile_id
              AND a.is_deleted = 0 AND a.is_public = 1
            ORDER BY a.id DESC LIMIT 1
        ) avatar ON true
        ORDER BY p.id DESC
        </script>
        """)
    List<MessageConversationVO> conversations(long userId, int limit, long offset, boolean unreadOnly, String keyword);
}
