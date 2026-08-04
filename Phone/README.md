# PhoneSensorCollector

휴대폰의 physical, digital, social 활동 데이터를 수집하고 로컬 데이터베이스와 Firebase Storage에 동기화하는 Android 앱입니다.

## 주요 기능

- 활동 전환과 걸음 수 기반 physical 데이터 수집
- 앱 사용 기록 기반 digital 데이터 수집
- 통화 기록 기반 social 데이터 수집
- BLE 근접 스캔과 장소 샘플링
- Room 데이터베이스 저장 및 CSV 내보내기
- WorkManager와 AlarmManager를 이용한 백그라운드 수집·복구·동기화
- 연락처 익명화와 장소·앱 카테고리 분류

## 개발 환경

- Android Studio bundled JDK 또는 JDK 17 이상
- Android SDK Platform 36
- 최소 지원 Android API 29
- Gradle Wrapper 8.11.1
- Android Gradle Plugin 8.9.1

Gradle과 Android 플러그인 버전은 저장소에 고정되어 있으므로 별도 Gradle 설치는 필요하지 않습니다.

## 빠른 시작

```powershell
git clone https://github.com/eunhwasong/PhoneSensorCollector.git
cd PhoneSensorCollector\Phone
```

1. `Phone` 폴더를 Android Studio에서 엽니다.
2. SDK Manager에서 Android SDK Platform 36을 설치합니다.
3. Firebase Console에서 패키지 `com.uvr.hqs_phone`용 `google-services.json`을 다운로드합니다.
4. 파일을 `app/google-services.json`에 저장합니다.
5. Gradle Sync 후 테스트와 debug 빌드를 실행합니다.

```powershell
.\gradlew.bat test
.\gradlew.bat assembleDebug
```

Firebase 설정과 새 기기 권한 설정을 포함한 자세한 절차는 [SETUP.md](SETUP.md)를 참고하세요.

## Firebase

- `firebase.json`: Firebase CLI 설정
- `storage.rules`: Firebase Storage 보안 규칙
- `app/google-services.json.example`: Android Firebase 설정 예시 구조

실제 `app/google-services.json`은 환경별 설정이므로 Git에 포함하지 않습니다. 다른 PC에서는 Firebase Console에서 다시 다운로드하거나 안전한 내부 경로를 통해 전달해야 합니다.

## Artifact 정책

다른 PC에서 프로젝트를 동일하게 구성하는 데 다음 파일은 필요하지 않습니다.

- `.gradle/`, `.kotlin/`, `.idea/`, `build/`, `outputs/`
- `node_modules/`
- `local.properties`
- 기기에서 추출한 DB, 로그, pull 디렉터리
- 로컬 분석용 audit/mapping TSV·Markdown 파일

이 항목들은 `.gitignore`에서 제외됩니다. 소스 코드, Android 리소스, 테스트, Gradle Wrapper, 버전 카탈로그, Firebase 규칙은 저장소에 포함합니다.

## 기기 권한

앱은 활동 인식, 위치, Bluetooth, 통화 기록, 알림 및 백그라운드 실행 권한을 사용합니다. 새 기기에 설치한 뒤 온보딩 화면의 안내에 따라 권한을 허용하고, Android 설정에서 사용 정보 접근 및 배터리 최적화 제외 설정을 완료해야 합니다.
