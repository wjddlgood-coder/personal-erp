# 입출금 ERP 자동수집기 (Android APK)

금융 앱(현대카드, 카카오뱅크 등)의 푸시 알림을 실시간으로 읽어 Google Sheets(Apps Script)로 자동 전송하는 개인용 안드로이드 앱입니다.

## GitHub Actions로 .apk 자동 빌드 방법
1. GitHub에서 새 저장소(Repository)를 **Private(비공개)**으로 생성합니다.
2. 이 압축 파일의 모든 내용(`.github` 폴더 포함)을 저장소에 업로드합니다.
3. 상단 **Actions** 탭 → **Build Android Debug APK** 완료 후 하단 **Artifacts → personal-erp-apk**를 다운로드합니다.
4. 다운로드된 압축 파일 안의 `app-debug.apk`를 스마트폰으로 옮겨 설치합니다.
