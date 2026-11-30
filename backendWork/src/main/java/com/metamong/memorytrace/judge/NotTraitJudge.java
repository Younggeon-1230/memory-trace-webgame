package com.metamong.memorytrace.judge;

/** 범인에게 없어야 하는 특징. 그 특징을 가지면 배제한다. */
public final class NotTraitJudge implements ExclusionJudge {

    @Override
    public ConditionType conditionType() {
        return ConditionType.NOT_TRAIT;
    }

    @Override
    public boolean excludes(PokemonProfile profile, String conditionValue) {
        return profile.traitCodes().contains(ConditionValues.text(conditionValue));
    }
}
