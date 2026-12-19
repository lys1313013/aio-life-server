package top.aiolife.relationship.service.impl;

import java.util.Set;

final class RelationshipDirection {
    static final Set<String> ONE_WAY_TYPES = Set.of("mentor", "子女", "学生", "暗恋", "母亲", "父亲", "父母", "老师");

    private RelationshipDirection() {}

    static String resolve(String type, String direction) {
        return (type != null && ONE_WAY_TYPES.contains(type)) || "单向".equals(direction) ? "单向" : "双向";
    }
}
