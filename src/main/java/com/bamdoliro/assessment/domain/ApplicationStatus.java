package com.bamdoliro.assessment.domain;

import java.util.EnumSet;
import java.util.Set;

public enum ApplicationStatus {
    DRAFT, //임시저장
    SUBMITTED, //재제출
    FIRST_PASSED, //1차통과
    REJECTED, //불합격
    FINAL_PASSED; //최종합격

    public boolean canTransitionTo(ApplicationStatus next) {
        return allowedNext().contains(next);
    }

    private Set<ApplicationStatus> allowedNext() {
        return switch (this) {
            case DRAFT -> EnumSet.of(SUBMITTED);
            case SUBMITTED -> EnumSet.of(FIRST_PASSED, REJECTED);
            case FIRST_PASSED -> EnumSet.of(FINAL_PASSED, REJECTED);
            case REJECTED -> EnumSet.noneOf(ApplicationStatus.class);
            case FINAL_PASSED -> EnumSet.noneOf(ApplicationStatus.class);
        };
    }
}
