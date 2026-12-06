package com.bamdoliro.assessment.part3;

import com.bamdoliro.assessment.problems.Candidate;
import com.bamdoliro.assessment.problems.SelectionAlgorithm;
import com.bamdoliro.assessment.problems.SelectionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** 파트 3-1. 직접 추가한 테스트. */
class AdditionalSelectionAlgorithmTest {

    private static Candidate busan(String number, double score) {
        return new Candidate(number, score, true);
    }

    private static Candidate other(String number, double score) {
        return new Candidate(number, score, false);
    }

    private static List<String> numbers(List<Candidate> candidates) {
        return candidates.stream().map(Candidate::applicantNumber).toList();
    }

    @Test
    @DisplayName("정원 추가 합격점수는 정원번째 사람의 점수이다")
    void overPass() {
        List<Candidate> all = List.of(other("G0001", 100), busan("G0002", 90), busan("G0003", 80), busan("G0004", 80));

        SelectionResult result = SelectionAlgorithm.select(all, 2, 0);

        assertEquals(List.of("G0002", "G0003"), numbers(result.passed()));
        assertEquals(List.of("G0001", "G0004"), numbers(result.failed()));
    }

    @Test
    @DisplayName("점수가 같은경우에는 번호가 오름차순으로 출력되야 한다.")
    void sameScore() {
        List<Candidate> all = List.of(busan("G0003", 80), busan("G0002", 80), busan("G0001", 80));

        SelectionResult result = SelectionAlgorithm.select(all, 3, 0);

        assertEquals(List.of("G0001", "G0002", "G0003"), numbers(result.passed()));
        assertEquals(List.of(), result.failed());
    }

    @Test
    @DisplayName("정원이 0이면 전원 탈락이고 탈락 목록도 점수순으로 나와야 한다.")
    void zeroQuotaOrder() {
        List<Candidate> all = List.of(busan("G0002", 70), other("G0003", 90), busan("G0001", 70));

        SelectionResult result = SelectionAlgorithm.select(all, 0, 10);

        assertEquals(List.of(), result.passed());
        assertEquals(List.of("G0003", "G0001", "G0002"), numbers(result.failed()));
    }
}
