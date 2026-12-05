package com.bamdoliro.assessment.problems;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

public class SelectionAlgorithm {
    /**
     * 파트 3-1. 규칙은 README.md의 "파트 3-1" 절을 참고한다.
     *
     * @param candidates       지원자 목록. 입력 목록은 수정하지 않는다.
     * @param quota            선발 정원
     * @param otherRegionLimit 부산 외 지역 선발 한도
     */

    public static SelectionResult select(
            List<Candidate> candidates,
            int quota,
            int otherRegionLimit) {

        // 복사본 정렬
        List<Candidate> sorted = new ArrayList<>(candidates);
        sorted.sort(
                Comparator.comparingDouble(Candidate::score)
                        .reversed()
                        .thenComparing(Candidate::applicantNumber)
        );

        List<Candidate> passed = new ArrayList<>();
        List<Candidate> failed = new ArrayList<>();

        // 빈 목록, 0이하 정원을 먼저 처리
        if (sorted.isEmpty() || quota <= 0) {
            failed.addAll(sorted);
            return new SelectionResult(passed, failed);
        }

        // 기준 점수는 전체 정렬의 정원 점수
        int cutoffIndex = Math.min(quota, sorted.size()) - 1;
        double cutoffScore = sorted.get(cutoffIndex).score();

        int remainingQuota = quota;
        int remainingOtherRegion = otherRegionLimit;

        for (Candidate candidate : sorted) {
            if (remainingQuota > 0) {
                if (candidate.busan()) {
                    passed.add(candidate);
                    remainingQuota--;
                } else if (remainingOtherRegion > 0) {
                    passed.add(candidate);
                    remainingQuota--;
                    remainingOtherRegion--;
                } else {
                    // 지역 한도로 탈락시 정원은 줄이지 않음
                    failed.add(candidate);
                }
            } else if (Double.compare(candidate.score(), cutoffScore) == 0) {
                // 정원 충족 시 동점자는 지역무관 합격
                passed.add(candidate);
            } else {
                failed.add(candidate);
            }
        }

        return new SelectionResult(passed, failed);
    }
}