# PhoneSensorCollector

스마트폰에서 신체 활동, 앱 사용, 통화 활동을 수집하는 Android 앱입니다. 수집한 데이터를 기기의 Room 데이터베이스에 저장하고, CSV로 내보내거나 Firebase에 동기화할 수 있습니다.

## 주요 기능

- 활동 전환과 걸음 수, 앱 사용 시간, 통화 활동 수집
- BLE 근접 신호와 장소 정보 기록
- 수집 기록 조회, CSV 내보내기, 백그라운드 동기화

## 빠른 시작

1. 저장소를 복제하고 Android Studio에서 `Phone` 폴더를 엽니다.
2. Android SDK Platform 36을 설치하고 Gradle을 동기화합니다. 앱은 Android 10(API 29) 이상에서 실행됩니다.
3. 앱을 실행하고 온보딩에서 사용할 기능에 필요한 권한을 허용합니다.

Firebase 동기화를 사용하려면 자체 Firebase 프로젝트에서 발급한 `google-services.json`을 `Phone/app/`에 둡니다. 설치와 설정 절차는 [설정 가이드](Phone/SETUP.md), 세부 기능은 [Android 프로젝트 README](Phone/README.md)를 참고하세요.
