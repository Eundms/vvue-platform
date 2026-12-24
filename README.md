# VVUE Platform

Spring MVC 서비스에서 사용하는 공통 라이브러리입니다. 첫 모듈은 HTTP 요청 완료 로그를 남기는 `io.vvue.platform:vvue-logging-spring-boot-starter:0.1.0`입니다.

## 빠른 시작

JDK 21을 사용합니다. 두 서비스와 같은 상위 폴더에 이 저장소를 복제하고 아래 명령을 실행합니다. 결과는 이 저장소의 `build/repo`에만 생성됩니다.

```sh
./gradlew clean test
./gradlew test -Pboot4
./gradlew publish
```

소비 프로젝트의 기존 Spring MVC와 SLF4J 2 구현을 사용합니다. Starter는 Spring Boot, Tomcat, Logback 버전을 전이 의존성으로 지정하지 않습니다.

### VVUE API · Java · Spring Boot 3.5.4

`settings.gradle`의 기존 `dependencyResolutionManagement.repositories` 안에 다음 저장소를 추가합니다. 프로젝트 저장소 추가 금지 정책을 유지합니다.

```groovy
exclusiveContent {
    forRepository { maven { url = uri('../vvue-platform/build/repo') } }
    filter { includeGroup 'io.vvue.platform' }
}
```

`build.gradle`의 dependencies 블록에 추가합니다.

```groovy
implementation 'io.vvue.platform:vvue-logging-spring-boot-starter:0.1.0'
```

### Promotion API · Kotlin · Spring Boot 4.2.0

`build.gradle.kts`에 추가합니다.

```kotlin
repositories {
    exclusiveContent {
        forRepository { maven { url = uri("../vvue-platform/build/repo") } }
        filter { includeGroup("io.vvue.platform") }
    }
}
dependencies {
    implementation("io.vvue.platform:vvue-logging-spring-boot-starter:0.1.0")
}
```

CI에서 사용하려면 동일한 디렉터리 구조로 두 저장소를 체크아웃하고 먼저 Starter를 빌드하거나 별도의 사설 Maven 저장소에 게시해야 합니다.

## 설정

별도 설정 없이 요청마다 UUID를 발급합니다. 애플리케이션의 기존 로그 포맷을 유지하며 메시지 부분에 JSON을 출력합니다. 한 줄 전체를 JSON으로 수집하려면 Spring Boot 기본 콘솔에 아래 설정을 적용합니다. 이 설정은 애플리케이션 전체 콘솔에 영향을 줍니다.

```properties
logging.structured.format.console=logstash
vvue.logging.enabled=true
vvue.logging.trust-request-id=false
```

`spring.application.name`이 없으면 서비스 이름으로 `application`을 사용합니다. 명시적으로 서비스별 이름을 지정하는 것을 권장합니다.

- `X-Request-Id` 응답 헤더와 요청 처리 스레드의 `MDC.get("requestId")`가 같습니다. 기존 traceId는 변경하지 않습니다.
- 신뢰할 수 있는 게이트웨이가 사용자 헤더를 제거하고 새 ID를 설정하는 환경에서만 trust-request-id를 켭니다. 영문, 숫자, 밑줄, 하이픈 1~64자만 허용합니다.
- `io.vvue.platform.http` 로거가 INFO 수준으로 메서드, 매핑 패턴, 상태 코드, 소요 시간을 남깁니다. 매핑이 없으면 unmatched로 표시합니다. 처리되지 않은 예외로 응답 상태가 정해지지 않은 경우 500으로 기록합니다.
- 원본 URL, 파라미터, 본문, 쿠키, 인증 헤더, 예외 메시지를 요청 완료 이벤트에 복사하지 않습니다. 다른 로거의 메시지나 기존 애플리케이션 로그를 마스킹하지 않습니다.
- 비동기 요청과 SSE는 연결 종료 시 기록합니다. 소요 시간은 연결 유지 시간을 포함합니다. 임의의 작업 스레드나 다른 서비스로 MDC를 자동 전파하지 않습니다.
- `vvue.logging.enabled=false`로 자동 등록을 끄거나 자체 VvueRequestLoggingFilter 빈을 등록할 수 있습니다.

## 검증

[HTTP 테스트](verification/LoggingSmokeTest.java)는 로컬 임의 포트에 테스트용 앱을 띄워 자동 등록, 응답 ID, JSON 로그, 민감한 테스트 값 제외를 확인합니다. 위 두 버전의 테스트는 동일한 메인 코드로 실행합니다.

소비 프로젝트에서도 확인하려면 별도 복사본에 의존성을 추가하고 이 파일을 `src/test/java/io/vvue/smoke/`로 복사한 뒤 아래 명령을 실행합니다.

```sh
./gradlew test --tests '*LoggingSmokeTest'
```

0.1.0 검증에는 VVUE API 4bbea10 및 Promotion API ccf431f의 테스트 클래스패스를 사용했습니다. 실제 운영 엔드포인트, 외부 DB 및 운영 로그 수집기는 이 테스트 범위에 포함되지 않습니다.
