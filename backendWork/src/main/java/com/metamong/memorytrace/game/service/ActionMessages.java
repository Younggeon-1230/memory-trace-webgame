package com.metamong.memorytrace.game.service;

/** 게임 행동의 응답 문구. 조사 결과 문구는 프론트의 mock 서버와 같다. 최초 처리와 재생이 같이 쓴다. */
final class ActionMessages {

    static final String INVESTIGATED = "새 단서를 수첩에 기록했습니다.";
    static final String INFERRED = "단서를 기록했습니다. 모은 단서에서 새로운 추론이 떠올랐습니다!";
    static final String ALREADY_INVESTIGATED = "이미 조사한 곳입니다.";
    /** 임시 재생 문구. 2-3에서 처음 응답의 문구를 다시 만들면 없앤다. */
    static final String ALREADY_PROCESSED = "이미 처리한 요청입니다.";

    private ActionMessages() {
    }
}
