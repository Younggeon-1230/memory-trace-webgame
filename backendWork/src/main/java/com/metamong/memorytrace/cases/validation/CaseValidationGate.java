package com.metamong.memorytrace.cases.validation;

import lombok.RequiredArgsConstructor;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

/**
 * 웹 서버가 포트를 열기 전에 사건을 검증한다 (docs/backend_design.md 7.1).
 * phase가 낮을수록 먼저 시작하며, 여기서 예외가 나면 애플리케이션 시작이 실패한다.
 */
@Component
@RequiredArgsConstructor
class CaseValidationGate implements SmartLifecycle {

    private static final int PHASE = -4096;

    private final CaseValidationService validation;
    private volatile boolean running;

    @Override
    public void start() {
        validation.validateAll();
        running = true;
    }

    @Override
    public void stop() {
        running = false;
    }

    @Override
    public boolean isRunning() {
        return running;
    }

    @Override
    public int getPhase() {
        return PHASE;
    }
}
