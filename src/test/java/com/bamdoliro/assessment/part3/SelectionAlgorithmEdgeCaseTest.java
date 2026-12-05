package com.bamdoliro.assessment.part3;

import com.bamdoliro.assessment.problems.Candidate;
import com.bamdoliro.assessment.problems.SelectionAlgorithm;
import com.bamdoliro.assessment.problems.SelectionResult;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SelectionAlgorithmEdgeCaseTest {

    private static Candidate busan(String number, double score) {
        return new Candidate(number, score, true);
    }

    private static Candidate other(String number, double score) {
        return new Candidate(number, score, false);
    }

    private static List<String> numbers(List<Candidate> candidates) {
        return candidates.stream()
                .map(Candidate::applicantNumber)
                .toList();
    }

    @Test
    @DisplayName("지원자가 없으면 합격과 불합격 모두 빈 목록이다")
    void emptyInputReturnsEmptyResult() {
        SelectionResult result =
                SelectionAlgorithm.select(List.of(), 3, 1);

        assertTrue(result.passed().isEmpty());
        assertTrue(result.failed().isEmpty());
    }

    @Test
    @DisplayName("음수 정원이면 전원 탈락하며 심사 순서를 유지한다")
    void negativeQuotaRejectsAllInReviewOrder() {
        List<Candidate> candidates = List.of(
                busan("G0002", 70),
                busan("G0001", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, -1, 1);

        assertTrue(result.passed().isEmpty());
        assertEquals(
                List.of("G0001", "G0002"),
                numbers(result.failed())
        );
    }

    @Test
    @DisplayName("동점자는 접수번호 오름차순으로 처리한다")
    void tiedCandidatesAreOrderedByApplicantNumber() {
        List<Candidate> candidates = List.of(
                busan("G0003", 90),
                busan("G0001", 90),
                busan("G0002", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, 1, 0);

        assertEquals(
                List.of("G0001", "G0002", "G0003"),
                numbers(result.passed())
        );
        assertTrue(result.failed().isEmpty());
    }

    @Test
    @DisplayName("정원이 남아도 타지역 한도가 소진되면 탈락한다")
    void regionalLimitCanLeaveQuotaUnfilled() {
        List<Candidate> candidates = List.of(
                other("G0001", 100),
                other("G0002", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, 3, 1);

        assertEquals(
                List.of("G0001"),
                numbers(result.passed())
        );
        assertEquals(
                List.of("G0002"),
                numbers(result.failed())
        );
    }

    @Test
    @DisplayName("정원 충족 후 동점자는 타지역 한도가 없어도 합격한다")
    void tieAfterQuotaIsFullIgnoresRegionalLimit() {
        List<Candidate> candidates = List.of(
                busan("G0001", 90),
                other("G0002", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, 1, 0);

        assertEquals(
                List.of("G0001", "G0002"),
                numbers(result.passed())
        );
        assertTrue(result.failed().isEmpty());
    }

    @Test
    @DisplayName("정원 충족 전 탈락한 동점자는 다시 합격시키지 않는다")
    void rejectedCandidateIsNotReconsidered() {
        List<Candidate> candidates = List.of(
                other("G0001", 90),
                busan("G0002", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, 1, 0);

        assertEquals(
                List.of("G0002"),
                numbers(result.passed())
        );
        assertEquals(
                List.of("G0001"),
                numbers(result.failed())
        );
    }

    @Test
    @DisplayName("기준 점수는 실제 마지막 합격자가 아닌 전체 목록에서 구한다")
    void cutoffUsesWholeListRatherThanLastPassedScore() {
        List<Candidate> candidates = List.of(
                other("G0001", 100),
                busan("G0002", 90),
                busan("G0003", 90)
        );

        SelectionResult result =
                SelectionAlgorithm.select(candidates, 1, 0);

        assertEquals(
                List.of("G0002"),
                numbers(result.passed())
        );
        assertEquals(
                List.of("G0001", "G0003"),
                numbers(result.failed())
        );
    }
}