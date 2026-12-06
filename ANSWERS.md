# 답변서

이름: 양유진

총 소요 시간: 약 19시간~21시간

## 파트 1. 버그 찾기

각 문제마다 다음 세 가지를 적습니다.

- 원인: 코드의 어느 부분이 왜 문제인가
- 수정: 무엇을 어떻게 바꿨는가
- 대안: 다른 해결 방법이 있었다면 무엇이고, 왜 이 방법을 골랐는가

### 문제 1. 상태 전이

원인: **1. Application.update()가 현재 상태를 검사하지 않는다.**
```java
public void update(Track track, String photoKey) {
    this.track = track;
    this.photoKey = photoKey;
}
```
-> 제출이 끝난 원서도 전형과 사진을 변경할 수 있게되고,  과제 규칙인 DRAFT에서만 수정 가능을 어기게 됩니다.

**2. changeStatus()가 검사 없이 상태를 대입한다.** 
```java
public void changeStatus(ApplicationStatus next) {
    this.status = next;
}
```
-> ApplicationStatus에 canTransitionTo()가 있지만 여기서 호출하지 않아 규칙이 정의되어 있어도 실제 변경을 막지 못한다.

(DRAFT → FINAL_PASSED: 제출도 안했는데 최종 합격이 가능함
SUBMITTED → DRAFT: 제출한 원서를 다시 수정 가능하게 만듦
REJECTED → SUBMITTED: 불합격 결과를 없애고 다시 심사 대상으로 만듦)

**3. 정의된 규칙 자체에도 오류가 있다**
```java
case REJECTED -> EnumSet.of(SUBMITTED);
```
-> 불합격은 종료 상태여야 하는데 재제출 상태로 이동하게 되어있다.

수정: **Application 안에서 변경 전에 검토하는 방식**
```java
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
```
**불합격하고 난 뒤 상태를 지운다**
```java
case REJECTED -> EnumSet.noneOf(ApplicationStatus.class);
```
**synchronized를 추가하여 같은 객체에서는 한 번에 하나의 제출 요청만 실행하도록 수정했다**
```java
public synchronized SubmitResult submit(long applicationId) {
  .....
}
```

대안: 서비스에서 검사할 수도 있다. 하지만 Application에 규칙을 두게되면 다른 서비스가 이 객체의 변경 메서드를 호출해도 동일한 규칙이 적용되므로 상태를 가진 객체가 자신의 변경을 검증하는 방식이 적합하다.

### 문제 2. 제출 실패가 성공처럼 보임

원인:
service/SubmissionService - 38~47행
common/ApiExceptionHandler - 8~16행

사진이 없으면 validateRequired가 BusinessException을 던진다. 이때 저장소에 장애가 발생하면 다른 실행 예외가 발생할 수 있다.
그런데 모두 catch(Exception e)에서 잡은 뒤 예외 대신 SubmitResult을 반환하여
```
사진이 없는 경우
→ MISSING_REQUIRED_FIELD 예외 발생
→ SubmissionService가 예외 잡음
→ 접수번호가 null인 결과 반환
→ ApiExceptionHandler는 정상 종료로 판단
→ 200 OK 반환
```

수정: 호출자에게 예외가 전달되어야 실패로 구분되어 오류가 처리되기에 **try-catch를 제거하고 예외를 그대로 전달**한다.
```java
validateRequired(application);
String number = numberIssuer.issue(application.getTrack());
application.markSubmitted(number);
repository.save(application);
                                                
return new SubmitResult(application.getId(), number);
```
-> ubmitErrorHandlingTest의 missingPhotoKey(), missingPhotoFile(), storageFailure()는 예외가 호출자에게 전달되길 요구하고 apiResponseOnMissingPhoto()는 200 대신 400을 요구한다.

대안: 대안으로는 로그를 남긴 뒤 throw e;로 다시 던지는 방법이 있다.

### 문제 3. 잘못된 입력에 대한 응답

원인:정의되지 않은 값이면 IllegalArgumentException, null이면 NullPointerException이 발생하는데 이 예외들은 BusinessException이 아니므로, 일반 예외 처리로 들어가 500 에러를 발생시키게 된다.
```java
private Track parseTrack(String track) {
    return Track.valueOf(track);
}
```

수정: 잘못된 전형을 보낸 건 요청 입력 오류이므로 400으로 구분해야 한다. 따라서 필요한 BusinessException, ErrorCode의 import도 추가해야 하여 수정해야 한다.
```java
private Track parseTrack(String track) {
    if (track == null || track.isBlank()) {
        throw new BusinessException(ErrorCode.INVALID_TRACK);
    }

    try {
        return Track.valueOf(track);
    } catch (IllegalArgumentException e) {
        throw new BusinessException(ErrorCode.INVALID_TRACK);
    }
}
```

대안: IllegalArgumentException을 모두 400으로 바꿀 수도 있다.

### 문제 4. 동시 요청

두 테스트가 실패하는 원인은 서로 같은가요, 다른가요? 각각 설명해 주세요.
다릅니다

원인:
1. 같은 원서를 동시에 제출하는 문제

   나중에 저장한 값이 앞의 결과를 덮어쓸 수도 있기 때문이다. DRAFT 검사 코드가 있지만, 두 요청이 들어올때 서로 다른 복사본을 검사하게되므로 중복 제출을 막지 못합니다.

2. 서로 다른 원서의 접수번호가 중복되는 문제

    ```java
    int current = counters.getOrDefault(track, 0);
    simulateSequenceStoreLatency();
    int next = current + 1;
    counters.put(track, next);
   ```
    읽기 -> 증가 -> 쓰기 전체가 하나로 묶여서 계산되지 않는다.

수정: compute()로 같은 키에 대한 읽기와 갱신을 한번에 처리할 수 있다.
```java
public String issue(Track track) {
    int next = counters.compute(track, (key, current) -> {
        simulateSequenceStoreLatency();
        return current == null ? 1 : current + 1;
    });

    return track.getCode() + String.format("%04d", next);
}
```
SubmissionService.submit()에 synchronized를 추가하여 같은 서비스 객체에서는 한 번에 하나의 제출 요청만 실행하도록 수정한다.
```java
public synchronized SubmitResult submit(long applicationId) {
    // 기존 제출 처리 코드
}
```

대안: 전형별로 AtomicInteger를 둘 수 있으며, 공유 DB의 잠금이나 조건부 갱신 등으로 중복 제출을 제어해야 한다.

이 해결 방법은 서버가 2대가 되어도 동작하나요? 그렇지 않다면 어떻게 해야 하나요?

아니다, synchronized, ConcurrentHashMap, AtomicInteger는 각 서버 메모리 안에서만 동작하기 때문에 실제 다중 서버에서는 공유 db를 보장해야 한다.

### 문제 5. 목록 조회

원인: 원서 목록은 한 번에 가져오게 되지만 이름은 반복문 안에서 개별로 조회된다.
```java
for (Application application : applications) {
    String name = applicantRepository.findById(application.getApplicantId())
            .map(a -> a.name())
            .orElse("(알 수 없음)");
}
```

수정: 해당 페이지의 지원자 ID 수집 -> findAllByIds()로 한 번에 조회 -> ID와 이름을 Map으로 연결 -> 기존 원서 순서대로 결과 생성할 수 있다. 필요한 import를 추가하고 이름을 조회하는 부분의 코드를 수정한다.
```java
if (applications.isEmpty()) {
    return List.of();
}

List<Long> applicantIds = applications.stream()
        .map(Application::getApplicantId)
        .distinct()
        .toList();

Map<Long, String> names = applicantRepository.findAllByIds(applicantIds)
        .stream()
        .collect(Collectors.toMap(
                applicant -> applicant.id(),
                applicant -> applicant.name()
        ));

List<ApplicationSummary> result = new ArrayList<>();
for (Application application : applications) {
    String name = names.getOrDefault(
            application.getApplicantId(), "(알 수 없음)");

    result.add(new ApplicationSummary(
            application.getId(),
            name,
            application.getTrack(),
            application.getStatus()
    ));
}
return result;
```
-> 조회 횟수가 정상적으로 처리된다.

대안: 실제 DB에서 JOIN으로 원서와 지원자 이름을 함께 조회하는 방법이 있다.

## 파트 2. 코드 읽고 답하기

`materials/07-issues.md` 의 이슈 요약과 해당 코드를 읽고 답합니다. 문항마다 3~8줄 정도면 충분합니다.
조건에 따라 답이 달라진다면 그 조건을 적어 주세요. 코드의 어느 부분을 보고 그렇게 판단했는지도 함께 적어 주세요.

### Q1. 같은 점수끼리의 순서 (materials/01, 05)

`findApprovedSpecialForm` 등은 `firstRoundScore desc` 로만 정렬합니다.

- (a) 점수가 같은 지원자들의 순서는 보장되나요? 같은 데이터로 다시 실행하면 달라질 수 있나요?
  - materials/01의 조회 메서드는 firstRoundScore.desc()만 지정하므로 동점자 사이의 순서는 보장되지 않는다. 또한 같은 데이터여도 실행 계획이나 저장 상태 등에 따라 순서가 달라질 수 있다.
- (b) `processForms` 의 부산 우선, 타지역 한도 로직에서 그 순서가 결과에 영향을 주는 경우를 예로 들어 주세요.
  - materials/05 processForms()에서 정원이 1명, 타지역 한도가 0명이고 부산 A와 타지역 B가 모두 90점이라고 가정한다. B부터 처리하면 B는 지역 한도로 탈락하고 A만 합격하게 된다. A부터 처리하면 A가 정원을 채운 뒤 B도 lastScore와 같은 점수이므로 지역 검사 없이 추가 합격한다.
- (c) 어떻게 고치겠습니까? 동점자 처리 규정이 아직 확정되지 않았다는 조건에서, "순서를 고정하는 것"과 "동점자 규칙을 정하는 것"이 어떻게 다른지 설명하고 이번 수정의 범위를 정해 주세요.
  - 점수가 높은 순으로 정렬한 뒤 form.id.asc()을 추가해 같은 데이터라면 언제 실행해도 처리 순서가 똑같이 고정되도록 수정한다. 이는 실행할 때마다 결과가 달라지지 않게 막지만 ID가 빠른 지원자를 우선으로 뽑는다는 동점자 선발 규칙과는 다르다. 따라서 이번 수정에서는 정렬 순서를 고정하는 것까지만 진행하고, 지역 한도와 동점자 추가 합격 중 무엇을 우선할지는 추후에 정해야한다. 정렬만 바뀌어도 합격자가 달라질 수 있어 수정 전후 결과를 비교하고 승인을 거쳐 반영한다.
  ```java
  //38행을 수정한다면 이렇게  
  .orderBy(
        form.score.firstRoundScore.desc(),
        form.id.asc()
    )
    ```
- (d) 이 수정을 H2 같은 인메모리 DB 테스트로 검증할 수 있나요? 있다면 무엇을, 없다면 왜 한계가 있는지 적어 주세요.
  - H2에서는 동점 지원자 데이터를 서로 다른 삽입 순서로 구성하고, 조회 결과가 점수 내림차순, ID 오름차순인지 검증할 수 있다. 또한 고정된 순서를 processForms()에 전달해 지역 한도와 경계 점수의 결과를 검증할 수 있다. 하지만 기존 쿼리에서 순서 변경이 재현되지 않는다고 PostgreSQL에서도 순서가 보장된다고 판단할 수 없다.

### Q2. 원서는 사용자당 하나 (materials/02, 04)

같은 사용자가 원서 제출 버튼을 빠르게 두 번 눌렀습니다.

- (a) `validateOnlyOneFormPerUser` 는 이 상황을 막을 수 있나요? 두 요청의 진행을 시간 순서로 설명해 주세요.
  - 완전히 막지 못한다. materials/02에서 findByUser()로 확인한 뒤 나중에 저장하므로, A조회 결과 없음 → B조회 결과 없음 → A저장 → B저장 순서로 실행되면 두 요청 모두 사전 검사를 통과하게 된다.
- (b) 마지막 방어선은 어디에 두어야 하나요? 운영 DB 에 그 방어선이 실제로 있는지는 어떻게 확인하겠습니까?
  - DB의 UNIQUE(user_id)를 마지막 방어선으로 둔다. 실제 운영 DB에서도 pg_constraint와 unique 인덱스 정의를 조회해 사용자 컬럼에 제약이 적용되어 있는지 확인한다.
- (c) 방어선에 걸리면 `DataIntegrityViolationException` 이 올라옵니다. `materials/04` 의 세 오류를 서로 구분해 처리하려면 무엇을 보고 판단하겠습니까? 세 오류를 모두 "이미 제출한 원서" 로 처리하면 어떤 문제가 생기나요?
  - 원인 예외의 SQLSTATE와 제약 이름을 함께 확인한다. 23505 + uk_form_user는 중복 원서, 23505 + uk_form_exam은 수험번호의 충돌, 23503 + fk_form_user는 사용자 참조 위반이며 실제 제약은 운영 DB에서 확인한다.모두 중복 제출로 판정되면 번호 발급에 문제와 데이터 참조 문제를 숨기고 사용자에게 잘못된 안내를 하게 된다.
- (d) 서버가 2대일 때 `synchronized` 로 충분한가요? 그렇지 않다면 대안은 무엇인가요?
  - 충분하지 않다. synchronized는 같은 JVM의 잠금을 공유하는 요청만 제어한다. 다중 서버에서는 DB의 제약을 유지하고, 필요하면 같은 사용자의 DB잠금을 건 뒤에 기존 원서 확인과 저장을 같은 트랜잭션에서 수행한다.

### Q3. 예외를 변환한 뒤의 트랜잭션 (materials/02)

원서를 저장하다 제약 위반이 났을 때, 이를 `FormAlreadySubmittedException` 같은 도메인 예외로 바꿔 던지려고 합니다.

- (a) `execute` 는 `@Transactional` 입니다. 예외를 바꿔 던지면 같은 트랜잭션에서 이미 한 쓰기는 어떻게 되나요? 이유와 함께 답해 주세요.
  - 변환한 도메인 예외가 RuntimeException이고 execute 밖으로 전달된다면, Spring의 기본적인 트랜잭션 설정에서는 같은 트랜잭션에서 이미 수행한 DB도 모두 롤백되기에 이미 한 쓰기도 함께 롤백됩니다.
- (b) 위반을 잡아서 삼키고 정상 응답을 돌려주면 어떤 문제가 생기나요?
  - 예외를 잡더라도 이미 rollback-only로 표시되거나 PostgreSQL 트랜잭션이 실패 상태로 나타나게 될 수 있다. catch는 예외를 잡을뿐이지 트랜잭션을 정상 상태로 복구시키지 않기 때문이다.
- (c) `Form` 의 id 생성 전략은 `IDENTITY` 입니다. `SEQUENCE` 였다면 제약 위반이 나는 시점과 예외를 잡아야 하는 위치가 어떻게 달라지나요?
  - IDENTITY는 INSERT를 실행해야 생성된 ID를 받을 수 있고, SEQUENCE는 ID를 먼저 받고 INSERT는 나중에 실행할 수 있습니다. 따라서 ID만 먼저 받아두고, 나중에 flush 또는 커밋할 때 제약 위반이 드러나며, 명시적 flush()까지 감싼 try-catch, 커밋을 포함하는 트랜잭션 호출 바깥에서 예외를 잡아야 한다.

### Q4. S3 파일 존재 확인 (materials/03)

`getGenerateDownloadPresignedUrlRequest` 는 파일이 없으면 `NoSuchKeyException` 을 잡아 `null` 을 돌려줍니다.

- (a) 서버 계정에 `s3:ListBucket` 권한이 없는 상태에서 존재하지 않는 키로 `headObject` 를 호출하면 S3 는 어떻게 응답하나요? 이 코드는 그때 어떻게 동작하나요?
  - 없는 객체를 조회해도 s3:ListBucket 권한이 없으면 S3는 403을 반환한다. 그리고 현재 코드는 NoSuchKeyException만 잡아 null을 반환한다.
- (b) 이 문제를 고치려면 어떻게 하겠습니까? 모든 `S3Exception` 을 잡아 `null` 로 처리하는 방식은 괜찮은가요?
  - 문제가 있는 곳까지 null로 만들면 안되기 때문에 실제 실행 역할의 권한과 버킷, prefix를 확인하고 필요한 최소 권한을 구성한다. 또한 S3Exception의 상태를 확인해 올바른 경로에서 확인된 404는 파일 부재로 처리하고, 403,5xx 등은 별도로 전달한다.
- (c) 고친 뒤에도 실패하는 경우에는 어떤 상태 코드와 메시지로 응답하겠습니까? 로그에는 무엇을 남기고, 무엇은 남기면 안 되나요?
  - null과 미등록 상태를 반환하고, 404로 처리하며 서버 권한 설정 오류는 500, 일시적인 문제는 503과 일반 안내 메시지로 구분한다. 로그에는 추적과 요청 ID, 작업명, S3 상태/오류 코드를 남기고, 접근키, 토큰, 개인정보가 포함된 원본 키는 기록하지 않는다.

### Q5. 테스트로 어디까지 증명하나 (materials/02, 04, 06)

테스트는 H2 인메모리 DB 로 실행되고, 운영은 PostgreSQL 입니다.

- (a) 수험번호 부여의 동시성 수정과 제약 위반 변환은 각각 H2 테스트로 어디까지 확인할 수 있나요? 확인할 수 없는 부분은 무엇인가요?
  - 수험번호 동시성 수정은 동시에 제출했을 때 번호가 중복되지 않고 저장되는지를 H2에서 확인할 수 있습니다. 또한 제약 위반 변환은 수험번호, 사용자 FK 위반 등을 각각 발생시켜 올바른 도메인 예외로 변환되고 트랜잭션이 롤백되는지 확인할 수 있습니다. 하지만 PostgreSQL예외에서 원인을 정확히 추출하는 코드까지 H2로 검증할 수 없습니다.
- (b) 그 부분을 어떻게 보완하겠습니까? 도구를 쓸 수 없다면 수동으로는 어떻게 확인하겠습니까?
  - 별도 PostgreSQL 환경에서 동시 제출과 제약 위반을 재현한다. 또한 자동화 도구가 없다면 두 DB세션으로 충돌을 재현하고, 애플리케이션 요청으로 응답, 로그, 롤백 결과를 확인한다.
- (c) 어떤 환경에서만 동작하는 코드(예: PostgreSQL 전용 기능)를 H2 테스트에서 어떻게 다루겠습니까? 그 선택의 비용은 무엇인가요?
  - PostgreSQL전용 기능은 분리해 H2에서는 대체 구현으로 흐름을 검증하고, 실제 기능은 PostgreSQL 통합 테스트로 검증합니다. 구현과 환경 유지에는 일부 비용이 들지만 운영 기능의 검증 공백을 줄일 수 있습니다.

### Q6. 이 수정을 어떻게 내보낼까 (materials/07)

`develop` 브랜치에 병합하면 곧바로 운영에 배포되고 되돌리기 어렵습니다. 이슈 A, B, C 의 수정이 준비되었습니다.

- (a) 병합하기 전에 운영 DB 와 설정에서 무엇을 먼저 확인하겠습니까? 그 확인이 어떤 결정을 바꾸나요?
  - 운영 DB의 사용자, 수험번호 unique제약, 기존 중복 데이터와 번호 구간을 확인하고, S3 실행 계정의 권한, prefix 설정을 먼저 확인할 것 입니다. 확인 결과에 따라 배포 가능 여부와 선행 작업을 결정하며 DB 제약이 없다면 데이터 정리와 제약 추가를 먼저 하고, S3 설정이 원인이라면 설정도 함께 수정하며, 동점자 규정이 미정이면 C의 배포는 보류할 것 입니다.
- (b) 세 수정을 한 번에 내보내겠습니까, 나눠서 내보내겠습니까? 나눈다면 순서와 이유를 적어 주세요.
  - 나눠서 배포할 것 입니다. 접수 마감이 임박하지 않았다는 가정에서 B->A->C 순서로 배포할 것 입니다. 사진 조회 오류를 먼저 해결하고 제출 동시성과 DB 정합성을 검증한 뒤 A를 반영합니다. 그러나 제출 장애가 확인되거나 마감이 임박했다면 A를 우선시합니다.
- (c) 배포한 뒤 무엇을 보면 수정이 잘 되었는지(또는 잘못되었는지) 알 수 있나요?
  - A는 제출 성공률, 수험번호 중복, 제약별 충돌, DB 잠금 대기를 확인한다. B는 사진 미등록이 정상 처리되는지와 S3권한 오류나 장애가 숨겨지지는 않는지 확인한다. C는 같은 고정 데이터로 결과가 재현되는지 확인한다.

## 파트 3. 문제풀이

### 3-1. 1차 선발

구현은 `SelectionAlgorithm` 에 작성합니다. 여기에는 다음을 적습니다.

- 풀이 방법과 시간 복잡도: 목록을 복사한 뒤 점수를 내림차순, 동점이면 접수번호를 기준으로 오름차순 정렬한다. 전체 정렬 목록에서는 min(정원, 지원자 수)번째 점수를 기준 점수로 구한다. 이후 부산 지원자는 남은 정원에 따라 타지역 지원자는 정원과 타지역 한도가 모두 남아 있을 때 합격시킨다. 정원이 찬 이후에는 지역과 관계없이 기준 점수와 같은 지원자를 추가 합격시킨다. 

  정렬에 O(n log n), 순회에 O(n)의 시간복잡도가 필요하므로 전체 시간 복잡도는 O(n log n)이다.
- 직접 추가한 테스트 케이스와 그 이유: 빈 지원자 목록은 기준 점수 조회 없이 빈 결과를 반환하는지 확인, 음수 정원은 전원 탈락시 불합격 목록도 심사 순서를 유지하는지 확인하고, 동점자의 접수번호 정렬은 동점자를 접수번호 오름차순으로 처리하는지 확인하며, 타지역 한도로 정원 미충족은 정원이 남아도 타지역 한도가 없으면 탈락하는지 확인하기 위한 테스트 케이스들을 추가시켰습니다
- 규칙 3(정원이 찬 뒤의 동점자 처리)에서 의도와 다르게 동작할 수 있는 상황을 하나 이상 찾아 주세요. 그 상황에서 어떻게 동작해야 한다고 생각하는지, 규칙을 어떻게 바꾸면 되는지도 적어 주세요.
  - 정원 1명, 타지역 한도 0명이고 부산 지원자와 타지역 지원자가 동점인 경우, 부산 지원자가 먼저 합격하면 타지역 지원자도 추가 합격해 지역 한도를 초과한다. 반대로 타지역 지원자가 먼저 처리되면 탈락하므로 처리 순서에 따라 결과도 달라지게 된다. 따라서 타지역 한도를 절대 상한으로 유지한다는 가정에서는 부산 지원자만 합격하는 것이 적절하다고 판단하기에 정원이 찬 뒤에는 기준 점수와 같은 지원자를 추가 합격시키지만 타지역 지원자는 타지역 한도가 남아 있을 때만 합격시키고 한도를 1감소시키는 것으로 규칙을 수정한다.

### 3-2. 수험번호 발급 설계

`materials/06` 은 원서를 제출할 때 수험번호를 발급하는 코드입니다. 전형 분류마다 시작 번호(1000, 2000, 3000, 4000)가 있고, 해당 범위의 최댓값에 1을 더해 번호를 부여합니다. `examination_number` 컬럼에는 unique 제약이 있습니다.

`examination_number` 컬럼은 `LongEncryptedConverter` 로 암호화되어 저장됩니다. 같은 값은 항상 같은 암호문이 되므로 동등 비교와 unique 제약은 동작하지만, 암호문의 대소 관계는 원래 숫자와 무관합니다.

접수 마감 직전에는 수백 명이 몇 분 안에 몰리고, 서버는 2대 이상입니다. `materials/02` 의 `execute` 가 `@Transactional` 이고, 번호는 이 안에서 계산되어 `save` 로 저장됩니다.

- (a) 현재 코드의 문제점을 3개 이상 찾아 주세요. 각각 어떤 상황에서 어떻게 나타나는지도 적습니다.
  1. 동시 요청에서 번호가 중복될 수 있다.
       기존 번호를 조회한 뒤 최댓값에 1을 더한다. 두 요청이 같은 최댓값을 읽으면 같은 번호를 생성하고, 한 요청은 저장 시 unique 제약 위반으로 실패한다.
  2. 번호 구간을 초과할 수 있다.
     현재 범위의 최댓값이 startNumber + 1000이어도 다시 1을 더하므로 다음 구간으로 넘어갈 수 있다.
  3. 정의되지 않은 전형도 번호를 발급한다.
     getStartNumber()의 default -> 0L 때문에 잘못된 전형을 거절하지 않고 1부터 번호를 발급할 수 있다.
  4. 요청마다 모든 번호를 조회한다.
     findAllExaminationNumber()로 전체 번호를 가져와 복호화한 뒤 순회하므로, 접수 인원이 늘수록 조회, 전송 비용이 증가한다.
- (b) 개선 방법을 2개 이상 제시하고 장단점을 비교해 주세요. 컬럼이 암호화되어 있다는 점이 선택지에 어떤 영향을 주는지도 함께 적어 주세요.
  - 전형별로 DB 카운터 행을 잠그고 증가시키는 방법은 다중 서버에서 안전하며 번호 증가와 원서 저장을 함께 롤백할 수 있지만 같은 전형의 요청은 트랜잭션 종료까지 기다려야 한다. 전형별로 DB 시퀀스를 사용하는 방법은 동시 요청에서 서로 다른 값을 빠르게 발급하지만 트랜잭션이 실패해도 번호가 반환되지 않아 빈 번호가 생기며 초기값 관리가 필요하다. 또한 암호화된 컬럼에는 숫자의 대소 관계가 보존되지 않아 범위 조회로 다음 번호를 계산할 수 없기에 번호 생성은 별도 카운터나 시퀀스로 분리하고 발급한 번호를 암호화해 저장하는 선택이 필요하다.
- (c) 하나를 골라 구체적으로 설계해 주세요. 클래스나 쿼리, 의사코드 수준이면 됩니다. 다음을 반드시 포함해 주세요.
  - 직렬화(또는 중복 방지)가 어디서 시작해서 언제 끝나는지, 번호 계산과 저장이 어느 트랜잭션에 속하는지
  - 번호 구간의 경계와 구간을 다 쓴 경우, 정의되지 않은 전형이 들어온 경우의 처리
  - 이 설계로 운영 DB 스키마를 바꿔야 하는지 
  
  **전형별 DB 카운터 행을 잠그는 방식**
  ```
  전형별 발급 구간:
  REGULAR -> 1001, 2000]
  MEISTER_TALENT -> 2001, 3000
  SOCIAL_INTEGRATION -> 3001, 4000
  SUPERNUMERARY -> 4001, 5000

  function submitForm(user, request):

    validateRequest(request)

    #정의되지 않은 전형은 거절
    range = 전형별 발급 구간에서 request.category 조회
    if range가 없음:
        throw INVALID_CATEGORY

    #DB 트랜잭션 시작
    BEGIN TRANSACTION

    try:
        if 해당 사용자의 원서가 이미 존재함:
            throw ALREADY_SUBMITTED

        form = 원서 생성 및 점수 계산

        #해당 전형의 행 잠금
        counter = SELECT last_issued
                  FROM exam_number_counter
                  WHERE category = request.category
                  FOR UPDATE

        if counter가 없음:
            throw COUNTER_CONFIGURATION_ERROR

        #잠금 보유 상태에서 다음 번호 계산
        nextNumber = counter.last_issued + 1

        # 발급 구간 검사
        if nextNumber > range.upper:
            throw NUMBER_RANGE_EXHAUSTED

        if nextNumber < range.lower:
            throw COUNTER_CONFIGURATION_ERROR

        #카운터 증가와 원서 저장은 같은 트랜잭션
        UPDATE exam_number_counter
        SET last_issued = nextNumber
        WHERE category = request.category

        form.assignExaminationNumber(nextNumber)

        #저장 시 기존 번호 암호화
        formRepository.save(form)
        formRepository.flush()

        #잠금 해제
        COMMIT

    catch error:
        ROLLBACK
        throw error

    return 제출 성공
  ```
  -> 주석 참고

  운영 DB 스키마는 새로운 카운터 테이블이 필요하며, 기존 데이터가 있다면 발급을 중단한 상태에서 번호를 검사해 초기값을 정해야 한다. 또한 기존 컬럼의 암호화 방식과 unique 제약과 사용자당 원서 하나를 보장하는 unique 제약도 유지해야 한다.
  

- (d) 제출이 중간에 실패해 번호가 비게 되는 것을 허용해도 될까요? 허용 여부에 따라 설계가 어떻게 달라지는지 가정을 밝히고 답해 주세요.
  - 유일성과 구간만 보장하면 빈 번호를 허용할 수도 있다. 이 경우에는 DB시퀀스로 발급하고, 제출이 실패해도 사용한 번호는 회수하지 않는다. 동시 처리에 유리하지만 빈 번호도 구간을 소모한다. 반대로 실패한 제출로 빈 번호가 생기면 안 된다고 가정하면, 카운터 증가와 원서 저장을 같은 트랜잭션에 묶고 실패 시 둘 다 롤백하므로 번호가 소모되지 않지만 같은 전형의 요청은 트랜잭션 종료까지 기다려야 한다.
- (e) 접수 마감 직전에 제출 요청이 한꺼번에 몰리면, 직렬화를 기다리는 요청은 DB 커넥션을 어떻게 쓰나요? 그로 인해 다른 API 에 생길 수 있는 문제와 완화 방법을 적어 주세요.
  - 이미 DB 커넥션을 확보한 상태이므로, 대기 요청이 많으면 커넥션 풀이 소진될 수 있으며, 목록 조회 등 다른 API도 커넥션을 얻지 못해 지연되거나 시간 초과가 발생한다. 입력 검증과 외부 호출은 가능한 한 잠금 전에 처리하고, 잠금 이후에는 번호 계산과 저장만 수행해 트랜잭션을 짧게 유지한다. 잠금, 트랜잭션 시간 제한, DB 접근 전 동시 요청 제한, 제한된 큐를 적용하고 풀 여유와 잠금 대기를 관찰한다.

## AI 도구 사용 기록

사용한 도구와 용도(없다면 "사용하지 않음"): 

코덱스: 기존 코드와 테스트 흐름 분석, 버그 원인 파악 및 수정 코드 제안, 서술형 답변 초안 작성과 설명 정리에 사용했습니다.
재미나이: Java 문법과 이해하기 어려운 개념을 확인하는 데 사용하였으며, 답변을 추가로 검토하는데 사용했습니다.
