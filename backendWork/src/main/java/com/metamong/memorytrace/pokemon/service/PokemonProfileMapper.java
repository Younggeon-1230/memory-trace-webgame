package com.metamong.memorytrace.pokemon.service;

import com.metamong.memorytrace.judge.PokemonProfile;
import com.metamong.memorytrace.pokemon.entity.Pokemon;
import com.metamong.memorytrace.pokemon.entity.PokemonTrait;
import java.util.Collection;
import java.util.HashSet;
import java.util.Set;
import java.util.stream.Collectors;

/** 포켓몬 캐시를 판정용 정보로 바꾼다. 게임의 배제와 사건 검증기가 같이 쓴다. */
public final class PokemonProfileMapper {

    private PokemonProfileMapper() {
    }

    /**
     * @param traits 특징 목록. 이 포켓몬의 것만 골라 쓰며, 화면에 보이지 않는 특징(is_judgment = FALSE)도 담는다
     */
    public static PokemonProfile toProfile(Pokemon pokemon, Collection<PokemonTrait> traits) {
        Set<String> types = new HashSet<>();
        types.add(pokemon.getType1());
        if (pokemon.getType2() != null) {
            types.add(pokemon.getType2());
        }
        Set<String> traitCodes = traits.stream()
                .filter(trait -> trait.getPokemon().getId().equals(pokemon.getId()))
                .map(PokemonTrait::getTraitCode)
                .collect(Collectors.toSet());
        return new PokemonProfile(types, pokemon.getHeightDm(), pokemon.getWeightHg(), pokemon.getShape(),
                pokemon.getColor(), traitCodes);
    }
}
