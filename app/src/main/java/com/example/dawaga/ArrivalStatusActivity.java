
package com.example.dawaga;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.widget.Toast;

import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.example.dawaga.location.LocationErrorActivity;
import com.example.dawaga.location.LocationPermissionActivity;
import com.example.dawaga.location.LocationReadiness;
import com.example.dawaga.location.LocationRules;
import com.example.dawaga.location.LocationShareSession;
import com.example.dawaga.location.ShareCountdown;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.KakaoMapReadyCallback;
import com.kakao.vectormap.KakaoMapSdk;
import com.kakao.vectormap.LatLng;
import com.kakao.vectormap.MapLifeCycleCallback;
import com.kakao.vectormap.MapView;
import com.kakao.vectormap.camera.CameraUpdateFactory;
import com.kakao.vectormap.label.LabelLayer;
import com.kakao.vectormap.label.LabelOptions;
import com.kakao.vectormap.label.LabelStyle;
import com.kakao.vectormap.label.LabelStyles;
import com.kakao.vectormap.label.LabelTextBuilder;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public class ArrivalStatusActivity extends AppCompatActivity {

    private MapView mapView;
    private DawagaFirebaseManager firebaseManager;
    private MemberStatusAdapter adapter;

    private String roomCode;
    private String placeName;

    private double destinationLat;
    private double destinationLng;

    // 내 위치 공유 (위치 담당: location 패키지)
    private LocationShareSession shareSession;
    /** 약속 시각(ms). 0이면 모름 -> 화면이 열리자마자 공유 시작 */
    private long meetTimeMillis;
    /** 권한 안내나 오류 화면을 이미 한 번 띄웠는지 (닫은 뒤 계속 다시 뜨지 않게) */
    private boolean locationFixShown;
    private final Handler shareHandler = new Handler(Looper.getMainLooper());
    private final Runnable startShareTask = this::startLocationSharing;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        // 1. 전달받은 약속 정보
        roomCode = getIntent().getStringExtra("ROOM_CODE");
        destinationLat = getIntent().getDoubleExtra(
                "DEST_LAT", 37.5926
        );
        destinationLng = getIntent().getDoubleExtra(
                "DEST_LNG", 127.0164
        );
        placeName = getIntent().getStringExtra("PLACE_NAME");

        if (roomCode == null || roomCode.isEmpty()) {
            roomCode = "TEST01";
        }

        if (placeName == null || placeName.isEmpty()) {
            placeName = "약속 장소";
        }

        // 2. 카카오 지도 초기화
        KakaoMapSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY);

        setContentView(R.layout.activity_arrival_status);

        // 3. 지도 연결
        mapView = findViewById(R.id.arrival_map_view);

        // 4. 친구 목록 연결
        RecyclerView recyclerView =
                findViewById(R.id.member_recycler_view);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        adapter = new MemberStatusAdapter(
                destinationLat,
                destinationLng
        );

        recyclerView.setAdapter(adapter);

        // 5. Firebase 초기화
        firebaseManager = new DawagaFirebaseManager();

        // 6. 카카오 지도 시작
        mapView.start(new MapLifeCycleCallback() {

            @Override
            public void onMapDestroy() {
                Log.d("ArrivalStatus", "지도가 종료되었습니다.");
            }

            @Override
            public void onMapError(Exception error) {
                Log.e("ArrivalStatus",
                        "지도 오류: " + error.getMessage(), error);

                Toast.makeText(
                        ArrivalStatusActivity.this,
                        "지도 오류가 발생했습니다.",
                        Toast.LENGTH_LONG
                ).show();
            }

        }, new KakaoMapReadyCallback() {

            @Override
            public void onMapReady(@NonNull KakaoMap kakaoMap) {

                Log.d("ArrivalStatus", "지도 연결 성공!");

                // 약속 장소 마커 표시
                addDestinationPin(
                        kakaoMap,
                        destinationLat,
                        destinationLng,
                        placeName
                );
            }
        });

        // 7. Firestore 실시간 친구 정보 수신
        listenRoomMembers();

        // 8. 내 위치 공유 준비 (onResume에서 시작, onPause에서 중지)
        meetTimeMillis = getIntent().getLongExtra("MEET_TIME", 0L);
        setupLocationSharing();
    }

    // 내 위치를 3초마다 Firestore에 올리고, 50m 안에 들어오면 도착으로 올리는 세션 준비
    private void setupLocationSharing() {
        SharedPreferences prefs = getSharedPreferences("DawagaPrefs", MODE_PRIVATE);
        String userId = prefs.getString("userId", null);
        String nickname = prefs.getString("nickname", "게스트");

        if (userId == null) {
            Log.w("ArrivalStatus", "저장된 userId가 없어 내 위치를 공유하지 않습니다.");
            Toast.makeText(this,
                    "닉네임을 먼저 등록해야 내 위치가 공유돼요.",
                    Toast.LENGTH_LONG).show();
            return;
        }

        shareSession = new LocationShareSession(
                this, firebaseManager, roomCode, userId, nickname,
                destinationLat, destinationLng, meetTimeMillis,
                new LocationShareSession.Listener() {
                    @Override
                    public void onMyProgress(double distanceM, int etaMinutes) {
                        // 목록은 Firestore 수신(listenRoomMembers)으로 갱신되므로 로그만 남긴다
                        Log.d("ArrivalStatus",
                                "내 남은 거리: " + Math.round(distanceM) + "m, 약 " + etaMinutes + "분");
                    }

                    @Override
                    public void onArrived() {
                        Toast.makeText(ArrivalStatusActivity.this,
                                "약속 장소에 도착했어요!",
                                Toast.LENGTH_LONG).show();
                    }

                    @Override
                    public void onPermissionMissing() {
                        openLocationFixScreen();
                    }

                    @Override
                    public void onShareEnded() {
                        Toast.makeText(ArrivalStatusActivity.this,
                                "약속 시간이 지나 위치 공유를 마쳤어요.",
                                Toast.LENGTH_LONG).show();
                    }
                });
    }

    // 공유 시간이 됐고 권한·GPS가 준비됐으면 위치 공유 시작
    private void startLocationSharing() {
        if (shareSession == null || shareSession.isArrived() || shareSession.isEnded()) {
            return;
        }

        // 약속 30분 뒤가 지났으면 권한 확인 없이 바로 종료 처리 (세션이 onShareEnded로 알린다)
        if (LocationRules.isShareEnded(System.currentTimeMillis(), meetTimeMillis)) {
            shareSession.start();
            return;
        }

        // 약속 10분 전보다 일찍 열렸으면 그 시각에 다시 시도
        if (meetTimeMillis > 0) {
            long remaining = ShareCountdown.remainingMillis(
                    System.currentTimeMillis(), meetTimeMillis);
            if (remaining > 0) {
                shareHandler.removeCallbacks(startShareTask);
                shareHandler.postDelayed(startShareTask, remaining);
                return;
            }
        }

        if (LocationReadiness.check(this) == LocationReadiness.State.READY) {
            shareSession.start();
        } else {
            openLocationFixScreen();
        }
    }

    // 권한이 없으면 권한 안내, GPS가 꺼져 있으면 오류 화면. 자동으로는 한 번만 띄운다
    private void openLocationFixScreen() {
        if (locationFixShown) {
            return;
        }
        locationFixShown = true;

        LocationReadiness.State state = LocationReadiness.check(this);
        if (state == LocationReadiness.State.NO_PERMISSION) {
            startActivity(new Intent(this, LocationPermissionActivity.class));
        } else if (state == LocationReadiness.State.LOCATION_OFF) {
            startActivity(new Intent(this, LocationErrorActivity.class));
        }
        // 돌아오면 onResume에서 다시 startLocationSharing()이 불린다
    }

    // 약속 장소 마커 표시
    private void addDestinationPin(
            KakaoMap kakaoMap,
            double lat,
            double lng,
            String name
    ) {

        LatLng destination = LatLng.from(lat, lng);

        LabelStyles styles = kakaoMap.getLabelManager()
                .addLabelStyles(
                        LabelStyles.from(
                                LabelStyle.from(R.mipmap.ic_launcher)
                                        .setTextStyles(24, Color.BLACK)
                        )
                );

        LabelOptions options = LabelOptions.from(destination)
                .setStyles(styles)
                .setTexts(new LabelTextBuilder().setTexts(name));

        LabelLayer layer = kakaoMap.getLabelManager().getLayer();

        if (layer != null) {
            layer.addLabel(options);
        }

        kakaoMap.moveCamera(
                CameraUpdateFactory.newCenterPosition(
                        destination, 16
                )
        );
    }

    // Firestore 실시간 멤버 수신
    private void listenRoomMembers() {

        firebaseManager.listenRoomMembers(roomCode, members -> {

            List<Map<String, Object>> memberList =
                    new ArrayList<>();

            // Firestore에서 받은 데이터를 Map 형태로 변환
            for (Object item : members) {

                if (item instanceof Map) {

                    Map<?, ?> rawData = (Map<?, ?>) item;

                    Map<String, Object> memberData =
                            new HashMap<>();

                    for (Map.Entry<?, ?> entry :
                            rawData.entrySet()) {

                        if (entry.getKey() instanceof String) {
                            memberData.put(
                                    (String) entry.getKey(),
                                    entry.getValue()
                            );
                        }
                    }

                    memberList.add(memberData);
                }
            }

            // 화면 목록 갱신
            runOnUiThread(() -> {
                adapter.updateMembers(memberList);

                Log.d(
                        "ArrivalStatus",
                        "실시간 멤버 수신: " + memberList.size() + "명"
                );
            });
        });
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (mapView != null) {
            mapView.resume();
        }

        // 내 위치 공유 시작 (화면이 보일 때만)
        startLocationSharing();
    }

    @Override
    protected void onPause() {
        super.onPause();

        if (mapView != null) {
            mapView.pause();
        }

        // 내 위치 공유 중지
        shareHandler.removeCallbacks(startShareTask);
        if (shareSession != null) {
            shareSession.stop();
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }
    }
}
