package com.metamong.memorytrace.cases.validation;

import com.metamong.memorytrace.cases.entity.CaseFile;
import com.metamong.memorytrace.cases.entity.Clue;
import com.metamong.memorytrace.cases.entity.EvidenceRule;
import com.metamong.memorytrace.cases.repository.CaseFileRepository;
import com.metamong.memorytrace.cases.repository.CaseSuspectRepository;
import com.metamong.memorytrace.cases.repository.CluePrerequisiteRepository;
import com.metamong.memorytrace.cases.repository.ClueRepository;
import com.metamong.memorytrace.pokemon.entity.PokemonTrait;
import com.metamong.memorytrace.pokemon.repository.PokemonTraitRepository;
import com.metamong.memorytrace.pokemon.service.PokemonProfileMapper;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** 공개 여부·검증 상태와 관계없이 모든 사건을 읽는다. */
@Component
@RequiredArgsConstructor
class CaseDefinitionLoader {

    private final CaseFileRepository cases;
    private final CaseSuspectRepository suspects;
    private final ClueRepository clues;
    private final CluePrerequisiteRepository prerequisites;
    private final PokemonTraitRepository traits;

    @Transactional(readOnly = true)
    public List<CaseDefinition> loadAll() {
        List<PokemonTrait> allTraits = traits.findAll();
        Set<String> judgmentCodes = allTraits.stream()
                .filter(PokemonTrait::isJudgment)
                .map(PokemonTrait::getTraitCode)
                .collect(Collectors.toSet());
        return cases.findAll().stream()
                .map(caseFile -> load(caseFile, allTraits, judgmentCodes))
                .toList();
    }

    private CaseDefinition load(CaseFile caseFile, List<PokemonTrait> allTraits, Set<String> judgmentCodes) {
        Long caseId = caseFile.getId();
        return new CaseDefinition(caseId, caseFile.getCaseCode(), caseFile.isEnabled(),
                caseFile.getAnswerPokemon().getId(),
                suspects.findByCaseFileIdOrderByDisplayOrderAscIdAsc(caseId).stream()
                        .map(s -> new CaseDefinition.Suspect(s.getPokemon().getId(),
                                PokemonProfileMapper.toProfile(s.getPokemon(), allTraits)))
                        .toList(),
                clues.findByCaseIdWithRule(caseId).stream().map(CaseDefinitionLoader::toDefinition).toList(),
                prerequisites.findTouchingCase(caseId).stream()
                        .map(p -> new CaseDefinition.Prerequisite(p.getClue().getId(), p.getRequiredClue().getId()))
                        .toList(),
                judgmentCodes);
    }

    private static CaseDefinition.ClueDefinition toDefinition(Clue clue) {
        EvidenceRule rule = clue.getRule();
        return new CaseDefinition.ClueDefinition(clue.getId(), clue.getClueCode(), clue.getKind(),
                rule == null ? null : rule.getConditionType(),
                rule == null ? null : rule.getConditionValue(),
                clue.isCore(), clue.getAreaX(), clue.getAreaY(), clue.getAreaW(), clue.getAreaH());
    }
}
