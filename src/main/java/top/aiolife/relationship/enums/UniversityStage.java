package top.aiolife.relationship.enums;

import lombok.Getter;
import lombok.RequiredArgsConstructor;

@Getter
@RequiredArgsConstructor
public enum UniversityStage {
    UNDERGRADUATE("本科"),
    MASTERS("硕士"),
    DOCTORAL("博士");

    private final String label;
}
