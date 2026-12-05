package com.metamong.memorytrace.cases.validation;

import com.metamong.memorytrace.cases.entity.ValidationStatus;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 모든 사건을 검사한 뒤 결과를 한 번에 반영한다. 검사 중 예상하지 못한 예외가 나면 아무것도 쓰지 않는다.
 * 이 메서드에는 트랜잭션을 걸지 않는다(검사 트랜잭션이 끝난 뒤에 반영한다).
 */
@Slf4j
@Service
@RequiredArgsConstructor
class CaseValidationService {

    private final CaseDefinitionLoader loader;
    private final CaseValidator validator;
    private final CaseValidationResultWriter writer;

    public void validateAll() {
        Map<CaseDefinition, List<ValidationViolation>> checked = new LinkedHashMap<>();
        try {
            for (CaseDefinition definition : loader.loadAll()) {
                checked.put(definition, validator.validate(definition));
            }
            Map<Long, ValidationStatus> results = new LinkedHashMap<>();
            checked.forEach((definition, violations) -> results.put(definition.caseId(),
                    violations.isEmpty() ? ValidationStatus.VALID : ValidationStatus.INVALID));
            writer.write(results);
        } catch (RuntimeException e) {
            log.error("[CaseValidator] 검증 중단: 예상하지 못한 오류. 사건 상태를 변경하지 않고 시작을 중단합니다", e);
            throw e;
        }
        checked.forEach(CaseValidationService::report);
        long failed = checked.values().stream().filter(violations -> !violations.isEmpty()).count();
        log.info("[CaseValidator] 검증 완료: 전체 {}, 통과 {}, 실패 {}",
                checked.size(), checked.size() - failed, failed);
    }

    private static void report(CaseDefinition definition, List<ValidationViolation> violations) {
        String code = definition.caseCode();
        if (violations.isEmpty()) {
            log.info("[CaseValidator] {} PASS (A 11/11, B 6/6)", code);
            if (!definition.enabled()) {
                log.info("[CaseValidator] {} VALID (is_enabled=FALSE 이므로 비공개)", code);
            }
            return;
        }
        violations.forEach(v ->
                log.error("[CaseValidator] {} FAIL {} {}: {}", code, v.code(), v.name(), v.detail()));
        log.warn("[CaseValidator] {} INVALID, 위반 {}건", code, violations.size());
    }
}
