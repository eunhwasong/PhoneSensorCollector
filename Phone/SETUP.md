# PhoneSensorCollector 다른 PC 설정 가이드

이 프로젝트는 휴대폰의 physical/digital/social 활동 데이터를 수집하고 Firebase Storage로 동기화하는 Android 앱입니다.

## 필요한 환경

- Android Studio의 bundled JDK 또는 JDK 17 이상
- Android SDK Platform 36
- Android Studio가 설치한 Android SDK와 Gradle Wrapper
- Android 기기 또는 API 29 이상 에뮬레이터

Gradle Wrapper가 Gradle 8.11.1을 사용하고 Android Gradle Plugin 버전은 `gradle/libs.versions.toml`에 고정되어 있습니다. Gradle을 별도로 설치할 필요는 없습니다.

## 설치 순서

1. 저장소를 clone합니다.

   ```powershell
   git clone https://github.com/eunhwasong/PhoneSensorCollector.git
   cd PhoneSensorCollector\Phone
   ```

2. `Phone` 폴더를 Android Studio에서 엽니다.

3. SDK Manager에서 Android SDK Platform 36을 설치합니다.

4. Firebase를 사용하는 경우 `app/google-services.json`을 준비합니다.

   - Firebase Console에서 Android 앱 패키지 `com.uvr.hqs_phone`를 등록합니다.
   - 해당 앱의 `google-services.json`을 다운로드해 `app/google-services.json`으로 저장합니다.
   - 예시 구조는 `app/google-services.json.example`을 참고합니다.
   - 실제 파일은 환경별 Firebase 설정이므로 Git에 커밋하지 않습니다.

5. Android Studio가 `local.properties`를 자동 생성하도록 SDK 경로를 설정합니다. 이 파일도 PC별 경로이므로 커밋하지 않습니다.

6. 동기화 후 다음 명령으로 확인합니다.

   ```powershell
   .\gradlew.bat test
   .\gradlew.bat assembleDebug
   ```

## Firebase 설정

Firebase Storage 규칙은 `storage.rules`에 있고 Firebase CLI 설정은 `firebase.json`에 있습니다. 규칙을 배포할 때는 Firebase CLI 로그인 후 프로젝트를 선택해 실행합니다.

```powershell
firebase deploy --only storage
```

`google-services.json`은 저장소에 포함하지 않습니다. 다른 PC에서는 Firebase Console에서 다시 다운로드하거나 안전한 사내 공유 경로로 전달해야 합니다.

## 저장소에 포함하지 않는 파일

다음은 다른 PC에서 재생성되거나 기기 데이터가 포함될 수 있으므로 없어도 됩니다.

- `.gradle/`, `.kotlin/`, `.idea/`, `build/`, `outputs/`
- `node_modules/`
- `local.properties`
- `app/google-services.json`
- `db_pull_*`, `live_pull_*`, `size_calc_pull/`
- `lifelog_db_*`, `workdb_*`
- 로컬 분석용 audit/mapping TSV·Markdown 파일

소스 코드, Gradle Wrapper, 버전 카탈로그, Android 리소스, 테스트 코드, `firebase.json`, `storage.rules`는 저장소에 포함해야 합니다.

## 주요 권한

앱은 활동 인식, 위치, Bluetooth, 통화 기록, 알림 및 백그라운드 실행 권한을 사용합니다. 새 기기에 설치한 뒤 온보딩 화면에서 권한을 허용하고, 배터리 최적화 제외 및 사용 정보 접근 권한을 Android 설정에서 추가로 허용해야 수집 기능이 정상 동작합니다.
