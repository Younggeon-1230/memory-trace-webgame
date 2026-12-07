package com.metamong.memorytrace.pokemon.repository;

import com.metamong.memorytrace.pokemon.entity.PokemonTrait;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PokemonTraitRepository extends JpaRepository<PokemonTrait, Long> {

    /** 판정에는 화면에 보이지 않는 특징도 쓴다. */
    List<PokemonTrait> findByPokemonId(Integer pokemonId);

    /** 화면 조립용. 판정 특징과 도감 설명을 한 번에 읽고, 무엇을 보낼지는 호출하는 쪽에서 고른다. */
    List<PokemonTrait> findByPokemonIdInOrderById(Collection<Integer> pokemonIds);
}
