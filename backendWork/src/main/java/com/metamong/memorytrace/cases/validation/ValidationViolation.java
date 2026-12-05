package com.metamong.memorytrace.cases.validation;

/**
 * 예상된 검증 위반 한 건 (docs/backend_design.md 7.1).
 *
 * @param code   A1~A11, B1~B6
 * @param name   검사 이름
 * @param detail 원인과 관련 ID. 로그에만 남기고 응답에는 넣지 않는다
 */
record ValidationViolation(String code, String name, String detail) {
}
