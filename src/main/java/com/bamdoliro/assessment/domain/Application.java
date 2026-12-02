package com.bamdoliro.assessment.domain;

import com.bamdoliro.assessment.common.BusinessException;
import com.bamdoliro.assessment.common.ErrorCode;

public class Application {

    private Long id;
    private final long applicantId;
    private Track track;
    private String photoKey;
    private ApplicationStatus status; //원서상태 저장 위치
    private String applicantNumber;

    private Application(Long id, long applicantId, Track track, String photoKey,
                        ApplicationStatus status, String applicantNumber) {
        this.id = id;
        this.applicantId = applicantId;
        this.track = track;
        this.photoKey = photoKey;
        this.status = status;
        this.applicantNumber = applicantNumber;
    }

    //새 원서를 만들때 처음 상태는 draft
    public static Application create(long applicantId, Track track, String photoKey) {
        return new Application(null, applicantId, track, photoKey, ApplicationStatus.DRAFT, null);
    }

    /** 저장소가 값을 복사해서 주고받는 것을 흉내 내기 위한 복사 메서드. */
    public Application copy() {
        return new Application(id, applicantId, track, photoKey, status, applicantNumber);
    }

    public void assignId(long id) {
        this.id = id;
    }

    public void update(Track track, String photoKey) {
        if (this.status != ApplicationStatus.DRAFT) {
            throw new BusinessException(ErrorCode.NOT_EDITABLE);
        }

        this.track = track;
        this.photoKey = photoKey;
    }

    public void changeStatus(ApplicationStatus next) {
        if (!this.status.canTransitionTo(next)) {
            throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION);
        }

        this.status = next;
    }

    public void markSubmitted(String applicantNumber) {
        if (this.status != ApplicationStatus.DRAFT) {
            throw new BusinessException(ErrorCode.ALREADY_SUBMITTED);
        }
        this.applicantNumber = applicantNumber;
        this.status = ApplicationStatus.SUBMITTED;
    }

    public Long getId() {
        return id;
    }

    public long getApplicantId() {
        return applicantId;
    }

    public Track getTrack() {
        return track;
    }

    public String getPhotoKey() {
        return photoKey;
    }

    public ApplicationStatus getStatus() {
        return status;
    }

    public String getApplicantNumber() {
        return applicantNumber;
    }
}
