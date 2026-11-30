package com.metamong.memorytrace.judge;

import java.util.Objects;
import java.util.regex.Pattern;

/** 조건 값 읽기. 잘못된 값을 "배제 안 함"이나 "모두 배제"로 조용히 넘기지 않는다. */
final class ConditionValues {

    private static final Pattern DIGITS = Pattern.compile("[0-9]+");

    private ConditionValues() {
    }

    static String text(String conditionValue) {
        return Objects.requireNonNull(conditionValue, "conditionValue");
    }

    /** 검증기 A8과 같은 기준: 1 이상의 정수 문자열 */
    static int positiveInteger(ConditionType type, String conditionValue) {
        if (conditionValue != null && DIGITS.matcher(conditionValue).matches()) {
            try {
                int value = Integer.parseInt(conditionValue);
                if (value >= 1) {
                    return value;
                }
            } catch (NumberFormatException e) {
                // int 범위를 넘는 값은 아래의 예외로 알린다
            }
        }
        throw new IllegalArgumentException(
                type + " 조건 값은 1 이상의 정수여야 합니다: [" + conditionValue + "]");
    }
}
