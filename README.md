<img width="1789" height="637" alt="dawaga-logo-final" src="https://github.com/user-attachments/assets/8c3e3744-813a-47de-8beb-c3cd198302cb" />
<div align="center">



  <h1>다와가 · Dawaga</h1>
  <p><strong>“너 어디야? 다 와가?”</strong></p>
  <p>약속 장소로 향하는 친구들의 위치와 도착 현황을 한눈에 확인하는 Android 앱입니다.</p>
</div>

## 앱 미리보기

<p align="center">
  <img width="1184" height="666" alt="image" src="https://github.com/user-attachments/assets/2ad9c0a5-63a9-470f-88fb-4b47a4f363bd" />

  <img width="1196" height="678" alt="image" src="https://github.com/user-attachments/assets/9edc9b63-d19d-42f8-af58-c458cce11a74" />

 <img width="1206" height="674" alt="image" src="https://github.com/user-attachments/assets/59d3ca1c-9a5b-48b5-b610-5a8808898579" />

</p>

## 왜 다와가를 만들었나요?

친구들과 약속을 잡으면 늘 같은 대화. “너 어디야?” 하고 물으면 “다 와가!”라는 답이 돌아왔지만, 막상 늦는 일이 잦았고 기다리는 친구는 계속 어디쯤이야? 라고 물어보는 상황이 발생한다. </br>
그래서 그 말에서 이름을 따온 **다와가**를 만들게 되었다. 약속 시간이 가까워지면 친구가 어디쯤 왔고 얼마나 남았는지, 채팅으로 한 명씩 묻지 않아도 지도에서 확인이 가능하다.

## 주요 기능

1. **약속 만들기** — 약속 장소와 날짜, 시간을 정하고 초대 코드를 친구에게 공유해요.
2. **약속 참여하기** — 초대 코드를 입력해 약속방에 들어가고 약속 정보와 참가자를 확인해요.
3. **실시간으로 도착 현황 보기** — 지도에서 약속 장소와 참가자의 위치를 보고, 목록에서 남은 거리와 예상 도착 시간을 확인해요.
4. **도착 결과 확인하기** — 참가자의 도착 순위를 확인하고, 지난 약속에서도 결과를 다시 볼 수 있어요.

## 위치 공유는 어떻게 동작하나요?

- **공유 시간** — 약속 시각 10분 전부터 위치를 공유할 수 있고, 약속 시각 30분 후에는 공유가 자동으로 종료돼요.
- **도착 판정** — 현재 위치에서 약속 장소까지의 직선거리가 200m 이내면 도착으로 처리해요.
- **예상 도착 시간** — 남은 직선거리와 분당 80m의 도보 속도를 기준으로 계산해요.
- **화면 갱신** — Google Play services의 Fused Location Provider로 위치를 받아오고, Cloud Firestore의 변경 사항을 구독해 참가자 상태를 갱신해요.

## 기술 스택

| 영역 | 기술 |
| --- | --- |
| Android 앱 | Java 17, Android XML, AndroidX |
| 지도 | Kakao Maps SDK |
| 위치 | Google Play services Location |
| 약속 및 참가자 데이터 | Firebase Cloud Firestore |
| 빌드 | Gradle Kotlin DSL |

## 로컬에서 실행하기

1. Android Studio에서 프로젝트를 열고 Gradle을 동기화해요. 빌드에는 Android SDK 37과 Java 17 이상이 필요해요.
2. Firebase 프로젝트에 패키지 이름 `com.example.dawaga`로 Android 앱을 등록하고 Cloud Firestore를 설정해요. Firebase에서 받은 `google-services.json`을 `app/`에 넣어요.
3. 프로젝트 루트의 `local.properties`에 Kakao 네이티브 앱 키를 추가해요.

   ```properties
   KAKAO_NATIVE_APP_KEY=your_kakao_native_app_key
   ```

4. Android 7.0(API 24) 이상의 기기 또는 에뮬레이터에서 `app` 모듈을 실행해요.
