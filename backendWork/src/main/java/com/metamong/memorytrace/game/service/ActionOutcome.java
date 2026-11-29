package com.metamong.memorytrace.game.service;

import com.metamong.memorytrace.game.dto.ActionResponse;

/** 행동 트랜잭션의 결과 (docs/backend_design.md 6.1). */
public sealed interface ActionOutcome {

    /** 이번 요청을 처리했다(REJECTED 포함). 응답은 행동 트랜잭션 안에서 완성한 DTO다. */
    record Completed(ActionResponse response) implements ActionOutcome {
    }

    /** 같은 requestId의 행이 이미 있어 아무것도 쓰지 않았다. 트랜잭션이 끝난 뒤 재생한다. */
    record AlreadyProcessed() implements ActionOutcome {
    }
}
