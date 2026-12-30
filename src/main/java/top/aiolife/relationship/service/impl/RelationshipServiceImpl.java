package top.aiolife.relationship.service.impl;

import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.neo4j.driver.Driver;
import org.neo4j.driver.Session;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import top.aiolife.relationship.pojo.entity.RelatesToRelationship;
import top.aiolife.relationship.pojo.req.RelationshipUpdateReq;
import top.aiolife.relationship.repository.PersonRepository;
import top.aiolife.relationship.repository.RelationshipRepository;
import top.aiolife.relationship.service.IRelationshipService;

/**
 * 关系 Service 实现
 */
@Service
@ConditionalOnProperty(name = "aio.life.neo4j.enabled", havingValue = "true", matchIfMissing = false)
@RequiredArgsConstructor
public class RelationshipServiceImpl implements IRelationshipService {

    private final RelationshipRepository relationshipRepository;
    private final PersonRepository personRepository;
    private final Driver driver;

    @Override
    public RelatesToRelationship createRelationship(
            RelatesToRelationship relationship, Long userId, String sourcePersonId, String targetPersonId) {
        try (Session session = driver.session()) {
            // 先验证两个人物存在且属于该用户
            var sourceCheck = session.run(
                    "MATCH (p:Person {id: $sourceId, userId: $userId}) RETURN p",
                    Map.of("sourceId", sourcePersonId, "userId", userId));
            var targetCheck = session.run(
                    "MATCH (p:Person {id: $targetId, userId: $userId}) RETURN p",
                    Map.of("targetId", targetPersonId, "userId", userId));

            if (!sourceCheck.hasNext() || !targetCheck.hasNext()) {
                throw new IllegalArgumentException("关联的人物不存在或无权操作");
            }

            // 创建关系
            var result = session.run(
                    """
                MATCH (source:Person {id: $sourceId}), (target:Person {id: $targetId})
                CREATE (source)-[r:RELATES_TO {
                    userId: $userId,
                    relationType: $relationType,
                    direction: $direction,
                    description: $description,
                    tags: $tags,
                    createdAt: datetime()
                }]->(target)
                RETURN elementId(r) as id, r.relationType as relationType, r.direction as direction, r.description as description, r.tags as tags, r.createdAt as createdAt
                """,
                    Map.of(
                            "sourceId",
                            sourcePersonId,
                            "targetId",
                            targetPersonId,
                            "userId",
                            userId,
                            "relationType",
                            relationship.getRelationType() != null ? relationship.getRelationType() : "",
                            "direction",
                            RelationshipDirection.resolve(relationship.getRelationType(), relationship.getDirection()),
                            "description",
                            relationship.getDescription() != null ? relationship.getDescription() : "",
                            "tags",
                            relationship.getTags() != null ? relationship.getTags() : ""));

            if (result.hasNext()) {
                var record = result.next();
                relationship.setId(record.get("id").asString());
                relationship.setRelationType(record.get("relationType").asString());
                relationship.setDirection(record.get("direction").asString());
                relationship.setDescription(
                        record.get("description").isNull()
                                ? ""
                                : record.get("description").asString());
                relationship.setTags(
                        record.get("tags").isNull() ? "" : record.get("tags").asString());
                relationship.setCreatedAt(LocalDateTime.now());
            }

            return relationship;
        }
    }

    @Override
    public RelatesToRelationship updateRelationship(Long userId, String relationshipId, RelationshipUpdateReq request) {
        try (Session session = driver.session()) {
            var changes = new HashMap<String, Object>();
            if (request.getRelationType() != null) {
                changes.put("relationType", request.getRelationType());
            }
            if (request.getDirection() != null) {
                changes.put("direction", request.getDirection());
            }
            if (request.hasField("description")) {
                changes.put("description", request.getDescription());
            }
            if (request.hasField("tags")) {
                changes.put("tags", request.getTags());
            }
            var result = session.run(
                    """
                    MATCH (:Person {userId: $userId})-[r:RELATES_TO]->(:Person {userId: $userId})
                    WHERE elementId(r) = $id
                    SET r += $changes
                    WITH r
                    SET r.direction = CASE WHEN r.relationType IN $oneWayTypes OR r.direction = '单向'
                        THEN '单向' ELSE '双向' END
                    RETURN r
                    """,
                    Map.of(
                            "userId",
                            userId,
                            "id",
                            relationshipId,
                            "changes",
                            changes,
                            "oneWayTypes",
                            RelationshipDirection.ONE_WAY_TYPES));
            if (!result.hasNext()) {
                throw new IllegalArgumentException("无权操作该关系或关系不存在");
            }
            var stored = result.single().get("r");
            var relationship = new RelatesToRelationship();
            relationship.setId(relationshipId);
            relationship.setRelationType(stored.get("relationType").asString(null));
            relationship.setDirection(stored.get("direction").asString(null));
            relationship.setDescription(stored.get("description").asString(null));
            relationship.setTags(stored.get("tags").asString(null));
            return relationship;
        }
    }

    @Override
    public void deleteRelationship(Long userId, String relationshipId) {
        try (Session session = driver.session()) {
            var result = session.run("""
                    MATCH (:Person {userId: $userId})-[r:RELATES_TO]->(:Person {userId: $userId})
                    WHERE elementId(r) = $id
                    DELETE r
                    """, Map.of("userId", userId, "id", relationshipId));
            if (result.consume().counters().relationshipsDeleted() == 0) {
                throw new IllegalArgumentException("无权操作该关系或关系不存在");
            }
        }
    }
}
