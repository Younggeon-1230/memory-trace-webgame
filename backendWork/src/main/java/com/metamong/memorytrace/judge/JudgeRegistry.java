package com.metamong.memorytrace.judge;

import java.util.Collection;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 조건 유형으로 판정기를 찾는다. 게임의 배제와 사건 검증기가 같은 레지스트리를 쓴다.
 * 모든 {@link ConditionType}에 판정기가 정확히 하나씩 있어야 만들어진다.
 */
public final class JudgeRegistry {

    private final Map<ConditionType, ExclusionJudge> judges = new EnumMap<>(ConditionType.class);

    public JudgeRegistry(Collection<? extends ExclusionJudge> candidates) {
        for (ExclusionJudge judge : candidates) {
            if (judges.putIfAbsent(judge.conditionType(), judge) != null) {
                throw new IllegalStateException("판정기가 중복 등록되었습니다: " + judge.conditionType());
            }
        }
        Set<ConditionType> missing = EnumSet.allOf(ConditionType.class);
        missing.removeAll(judges.keySet());
        if (!missing.isEmpty()) {
            throw new IllegalStateException("판정기가 없는 조건 유형이 있습니다: " + missing);
        }
    }

    /** 이 게임의 판정기 7종 */
    public static JudgeRegistry standard() {
        return new JudgeRegistry(List.of(new HasTypeJudge(), new NotTypeJudge(), new MaxHeightJudge(),
                new MaxWeightJudge(), new ShapeIsJudge(), new ColorIsJudge(), new NotTraitJudge()));
    }

    /** @return 이 규칙으로 용의자를 배제할 수 있으면 true */
    public boolean excludes(ConditionType type, String conditionValue, PokemonProfile profile) {
        return judges.get(type).excludes(profile, conditionValue);
    }
}
