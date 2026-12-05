package com.metamong.memorytrace.cases.validation;

import com.metamong.memorytrace.cases.entity.ValidationStatus;
import com.metamong.memorytrace.cases.repository.CaseFileRepository;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 모든 사건의 결과를 한 트랜잭션으로 반영한다. validation_status와 validated_at만 바꾼다 (D26). */
@Component
@RequiredArgsConstructor
class CaseValidationResultWriter {

    private final CaseFileRepository cases;
    private final Clock clock;

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void write(Map<Long, ValidationStatus> results) {
        LocalDateTime now = LocalDateTime.now(clock);
        results.forEach((caseId, status) -> cases.updateValidation(caseId, status, now));
    }
}
