package com.metamong.memorytrace.judge;

import java.util.Objects;
import java.util.Set;

/**
 * 판정에 쓰는 포켓몬 정보. 키와 몸무게는 DB의 정수 dm·hg 그대로이며 m·kg 값은 다루지 않는다.
 *
 * @param types      타입 1개 또는 2개
 * @param traitCodes 그 포켓몬의 특징 코드 전부(is_judgment와 관계없음)
 */
public record PokemonProfile(Set<String> types, int heightDm, int weightHg, String shape, String color,
                             Set<String> traitCodes) {

    public PokemonProfile {
        types = Set.copyOf(types);
        traitCodes = Set.copyOf(traitCodes);
        Objects.requireNonNull(shape, "shape");
        Objects.requireNonNull(color, "color");
    }
}
