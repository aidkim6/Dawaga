
package com.example.dawaga;

import com.example.dawaga.location.LocationErrorActivity;
import com.example.dawaga.location.LocationPermissionActivity;
import com.example.dawaga.location.LocationReadiness;
import com.example.dawaga.location.LocationRules;
import com.example.dawaga.location.LocationShareSession;
import com.example.dawaga.location.PromiseEndConfirmActivity;
import com.example.dawaga.location.PromiseEndedActivity;
import com.example.dawaga.location.ShareCountdown;

import android.content.Intent;
import android.graphics.Typeface;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.StyleSpan;
import android.util.Log;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.TextView;
import android.widget.Toast;
import android.widget.ImageButton;
import android.graphics.Color;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.kakao.vectormap.KakaoMap;
import com.kakao.vectormap.KakaoMapReadyCallback;
import com.kakao.vectormap.LatLng;
import com.kakao.vectormap.MapLifeCycleCallback;
import com.kakao.vectormap.MapView;
import com.kakao.vectormap.camera.CameraUpdateFactory;
import com.kakao.vectormap.label.LabelOptions;
import com.kakao.vectormap.label.LabelStyle;
import com.kakao.vectormap.label.LabelStyles;
import com.kakao.vectormap.label.LabelTextBuilder;

import java.util.List;
import java.util.Map;

public class ArrivalStatusActivity extends AppCompatActivity {

    private static final String TAG = "ArrivalStatusActivity";

    private MapView mapView;
    private KakaoMap kakaoMap;

    private TextView tvMemberCount;
    private Button btnCloseRoom;
    private final Runnable updateCloseRoomCountdown = this::renderCloseRoomButton;
    private boolean arrivalResumed;
    private boolean roomActive;
    private boolean closingRoom;
    private boolean closeRoomCountdownStyle;

    private RecyclerView recyclerView;
    private MemberStatusAdapter adapter;

    private DawagaFirebaseManager firebaseManager;
    private LocationShareSession shareSession;

    private String roomCode;
    private String myUserId;
    private String myNickname;
    private String placeName;
    private String hostId;

    private double destinationLat;
    private double destinationLng;

    private boolean isRoomEnded = false;
    private boolean isHandlingRoomEnd = false;

    // 위치 공유 (location 패키지)
    /** 약속 시각(ms). 0이면 모름 -> 시간으로 자동 중단하지 않음 */
    private long meetTimeMillis;
    /** 권한 안내나 오류 화면을 이미 한 번 띄웠는지 (닫은 뒤 계속 다시 뜨지 않게) */
    private boolean locationFixShown = false;

    /** 이 화면에서 방이 ACTIVE인 것을 한 번이라도 봤는지 (처음부터 종료된 방이면 17번 화면) */
    private boolean seenActiveRoom = false;

    /** 14 약속 종료 확인 화면에서 "약속 종료하기"를 누르면 마감 요청 */
    private final ActivityResultLauncher<Intent> endConfirmLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK) {
                            requestCloseRoom();
                        }
                    });

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_arrival_status);

        // 전달받은 정보
        Intent intent = getIntent();

        roomCode = intent.getStringExtra("ROOM_CODE");
        destinationLat = intent.getDoubleExtra("DEST_LAT", 0);
        destinationLng = intent.getDoubleExtra("DEST_LNG", 0);
        placeName = intent.getStringExtra("PLACE_NAME");

        myUserId = intent.getStringExtra("user_id");
        myNickname = intent.getStringExtra("nickname");
        meetTimeMillis = intent.getLongExtra("MEET_TIME", 0L);

        // 뷰 연결
        mapView = findViewById(R.id.arrival_map_view);
        tvMemberCount = findViewById(R.id.tv_member_count);
        btnCloseRoom = findViewById(R.id.btn_close_room);
        // 이전 버튼 연결
        ImageButton btnBack = findViewById(R.id.btn_back_arrival);

        btnBack.setOnClickListener(v -> {
            finish();
        });

        recyclerView = findViewById(R.id.member_recycler_view);

        // Firebase 초기화
        firebaseManager = new DawagaFirebaseManager();

        // 방장 전용 버튼은 처음에 숨김
        btnCloseRoom.setVisibility(View.GONE);

        // RecyclerView 설정
        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        adapter = new MemberStatusAdapter(
                destinationLat,
                destinationLng,
                myUserId
        );

        recyclerView.setAdapter(adapter);

        // 필수 정보 확인
        if (roomCode == null || myUserId == null) {
            Toast.makeText(
                    this,
                    "약속방 정보를 불러오지 못했습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        // 방 상태 실시간 감지
        listenRoomStatus();

        // 참여자 목록 실시간 감지
        listenRoomMembers();

        // 지도 시작
        startMap();

        // 약속 마감 버튼
        btnCloseRoom.setOnClickListener(v ->
                showCloseRoomDialog()
        );

        // 위치 공유 세션 생성
        createLocationSession();
    }

    // 방 상태 실시간 감지
    private void listenRoomStatus() {
        firebaseManager.listenRoomDetails(roomCode, room -> {
            if (isFinishing() || isDestroyed() || isRoomEnded) return;
            hostId = room.getString("hostId");
            if (hostId != null) adapter.setHostId(hostId);
            Long scheduledTime = room.getLong("meetTime");
            if (scheduledTime != null && scheduledTime > 0) meetTimeMillis = scheduledTime;
            String status = room.getString("status");
            roomActive = "ACTIVE".equals(status);
            renderCloseRoomButton();
            handleRoomStatus(status);
        });
    }

    private boolean isHostOfActiveRoom() {
        return roomActive && !isRoomEnded && myUserId != null && myUserId.equals(hostId);
    }

    private boolean canCloseRoomNow() {
        return isHostOfActiveRoom() && !isFinishing() && !closingRoom
                && System.currentTimeMillis() >= meetTimeMillis;
    }

    private void renderCloseRoomButton() {
        btnCloseRoom.removeCallbacks(updateCloseRoomCountdown);
        long now = System.currentTimeMillis();
        if (!isHostOfActiveRoom() || isFinishing()) {
            btnCloseRoom.setEnabled(false);
            btnCloseRoom.setVisibility(View.GONE);
            return;
        }
        if (meetTimeMillis > 0 && !LocationRules.isShareWindow(now, meetTimeMillis)) {
            btnCloseRoom.setEnabled(false);
            btnCloseRoom.setVisibility(View.GONE);
            if (arrivalResumed) {
                btnCloseRoom.postDelayed(updateCloseRoomCountdown, ShareCountdown.remainingMillis(now, meetTimeMillis));
            }
            return;
        }

        long remaining = meetTimeMillis - now;
        boolean countingDown = remaining > 0;
        if (countingDown != closeRoomCountdownStyle) {
            closeRoomCountdownStyle = countingDown;
            btnCloseRoom.setBackgroundResource(countingDown
                    ? R.drawable.bg_close_room_countdown : R.drawable.bg_close_room_action);
            btnCloseRoom.setTextColor(getColor(countingDown ? R.color.close_room_countdown_text : R.color.white));
            btnCloseRoom.setTypeface(btnCloseRoom.getTypeface(), countingDown ? Typeface.NORMAL : Typeface.BOLD);
        }
        if (countingDown) {
            String label = "약속 시작까지 ";
            SpannableString countdown = new SpannableString(label + ShareCountdown.format(remaining));
            countdown.setSpan(new StyleSpan(Typeface.BOLD), label.length(), countdown.length(),
                    Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            btnCloseRoom.setText(countdown);
        } else {
            btnCloseRoom.setText(closingRoom ? "마감 중…" : "약속 마감");
        }
        btnCloseRoom.setEnabled(!countingDown && !closingRoom);
        btnCloseRoom.setVisibility(View.VISIBLE);
        if (countingDown && arrivalResumed) {
            btnCloseRoom.postDelayed(updateCloseRoomCountdown, (remaining - 1) % 1000 + 1);
        }
    }

    // 방 상태에 따른 화면 이동
    private void handleRoomStatus(String status) {

        if (isFinishing() || isDestroyed() || isRoomEnded) {
            return;
        }

        if ("ACTIVE".equals(status)) {
            seenActiveRoom = true;
        }

        // 이미 종료된 방에 들어왔으면 결과 대신 17 종료된 약속 화면
        if ("CLOSED".equals(status) && !seenActiveRoom) {

            isRoomEnded = true;

            stopRoomActivity();

            PromiseEndedActivity.start(this, roomCode);
            finish();

        } else if ("CLOSED".equals(status)) {

            // 이 화면을 보고 있는 동안 방장이 마감함 -> 도착 결과
            isRoomEnded = true;

            stopRoomActivity();

            Intent intent = new Intent(
                    ArrivalStatusActivity.this,
                    ArrivalResultActivity.class
            );

            intent.putExtra("ROOM_CODE", roomCode);

            startActivity(intent);
            finish();

        } else if ("EXPIRED".equals(status)) {

            // 약속 시간이 지나 종료됨 -> 17 종료된 약속 화면
            isRoomEnded = true;

            stopRoomActivity();

            PromiseEndedActivity.start(this, roomCode);
            finish();
        }
    }

    // 약속 마감 확인 -> 14 약속 종료 확인 화면
    private void showCloseRoomDialog() {

        if (!canCloseRoomNow()) {
            return;
        }

        endConfirmLauncher.launch(
                new Intent(this, PromiseEndConfirmActivity.class)
        );
    }

    // 약속 마감 요청 (14번 화면에서 "약속 종료하기"를 눌렀을 때)
    private void requestCloseRoom() {

        if (!canCloseRoomNow()) {
            return;
        }

        closingRoom = true;
        renderCloseRoomButton();

        firebaseManager.closeRoom(
                roomCode,
                myUserId,
                new DawagaFirebaseManager.OnRoomClosedListener() {

                    @Override
                    public void onSuccess() {

                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        Toast.makeText(
                                ArrivalStatusActivity.this,
                                "약속이 마감되었습니다.",
                                Toast.LENGTH_SHORT
                        ).show();
                    }

                    @Override
                    public void onFailure(Exception e) {

                        if (isFinishing() || isDestroyed()) {
                            return;
                        }

                        closingRoom = false;
                        renderCloseRoomButton();

                        Toast.makeText(
                                ArrivalStatusActivity.this,
                                "약속 마감에 실패했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                        Log.e(TAG, "약속 마감 실패", e);
                    }
                }
        );
    }

    // 참여자 목록 실시간 감지
    private void listenRoomMembers() {

        firebaseManager.listenRoomMembers(
                roomCode,
                members -> {

                    if (isRoomEnded || isFinishing()) {
                        return;
                    }

                    adapter.updateMembers(members);

                    if (tvMemberCount != null) {
                        tvMemberCount.setText(
                                "참여자 " + members.size() + "명"
                        );
                    }
                }
        );
    }

    // 위치 공유 세션 생성
    private void createLocationSession() {

        shareSession = new LocationShareSession(
                this,
                firebaseManager,
                roomCode,
                myUserId,
                myNickname,
                destinationLat,
                destinationLng,
                meetTimeMillis,
                new LocationShareSession.Listener() {

                    @Override
                    public void onMyProgress(
                            double distanceM,
                            int etaMinutes
                    ) {
                        Log.d(
                                TAG,
                                "현재 거리: " + distanceM +
                                        "m, 예상 도착: " + etaMinutes + "분"
                        );
                    }

                    @Override
                    public void onArrived() {
                        Log.d(TAG, "도착 처리 완료");
                    }

                    @Override
                    public void onPermissionMissing() {
                        openLocationFixScreen();
                    }

                    @Override
                    public void onShareEnded() {

                        // 약속 시간 + 30분 경과 시 약속방 자동 종료
                        firebaseManager.autoCloseRoomAfterExpiration(roomCode);

                        Toast.makeText(
                                ArrivalStatusActivity.this,
                                "약속 시간이 지나 위치 공유와 약속이 종료되었어요.",
                                Toast.LENGTH_LONG
                        ).show();
                    }
                }
        );
    }

    // 권한이 없으면 위치 권한 안내, GPS가 꺼져 있으면 위치 오류 화면. 자동으로는 한 번만 띄운다
    private void openLocationFixScreen() {

        if (locationFixShown || isRoomEnded || isFinishing()) {
            return;
        }

        locationFixShown = true;

        LocationReadiness.State state = LocationReadiness.check(this);

        if (state == LocationReadiness.State.NO_PERMISSION) {
            startActivity(new Intent(this, LocationPermissionActivity.class));
        } else if (state == LocationReadiness.State.LOCATION_OFF) {
            startActivity(new Intent(this, LocationErrorActivity.class));
        }
        // 돌아오면 onResume에서 다시 startLocationSharingIfReady()가 불린다
    }

    // 지도 시작
    private void startMap() {

        mapView.start(
                new MapLifeCycleCallback() {

                    @Override
                    public void onMapDestroy() {
                        Log.d(TAG, "지도 종료");
                    }

                    @Override
                    public void onMapError(Exception error) {
                        Log.e(TAG, "지도 오류", error);
                    }
                },

                new KakaoMapReadyCallback() {

                    @Override
                    public void onMapReady(KakaoMap kakaoMap) {

                        ArrivalStatusActivity.this.kakaoMap = kakaoMap;

                        kakaoMap.moveCamera(
                                CameraUpdateFactory.newCenterPosition(
                                        LatLng.from(
                                                destinationLat,
                                                destinationLng
                                        ),
                                        16
                                )
                        );

                        // 약속 장소 마커 스타일 생성
                        LabelStyles styles = kakaoMap.getLabelManager()
                                .addLabelStyles(
                                        LabelStyles.from(
                                                LabelStyle.from(R.drawable.ic_destination_pin)
                                                        .setTextStyles(16, Color.BLACK)
                                        )
                                );

// 약속 장소에 마커 표시
                        LabelOptions options = LabelOptions.from(
                                        LatLng.from(destinationLat, destinationLng)
                                ).setStyles(styles)
                                .setTexts(
                                        new LabelTextBuilder().setTexts("약속 장소"));
// 지도에 마커 추가
                        kakaoMap.getLabelManager()
                                .getLayer()
                                .addLabel(options);
                    }

                    @Override
                    public LatLng getPosition() {
                        return LatLng.from(
                                destinationLat,
                                destinationLng
                        );
                    }

                    @Override
                    public int getZoomLevel() {
                        return 16;
                    }
                }
        );
    }

    // 위치 공유 시작
    private void startLocationSharingIfReady() {

        if (isRoomEnded || isFinishing() || isDestroyed()) {
            return;
        }

        if (shareSession == null || shareSession.isArrived() || shareSession.isEnded()) {
            return;
        }

        // 약속 30분 뒤가 지났으면 권한 확인 없이 종료 처리 (세션이 onShareEnded로 알린다)
        if (LocationRules.isShareEnded(System.currentTimeMillis(), meetTimeMillis)) {
            shareSession.start();
            return;
        }

        if (LocationReadiness.check(this) == LocationReadiness.State.READY) {
            shareSession.start();
        } else {
            openLocationFixScreen();
        }
    }

    // 방 종료 시 모든 작업 중지
    private void stopRoomActivity() {

        if (shareSession != null) {
            shareSession.stop();
        }

        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }

        if (btnCloseRoom != null) {
            btnCloseRoom.removeCallbacks(updateCloseRoomCountdown);
            btnCloseRoom.setEnabled(false);
            btnCloseRoom.setVisibility(View.GONE);
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        arrivalResumed = true;
        renderCloseRoomButton();

        if (mapView != null) {
            mapView.resume();
        }

        if (!isRoomEnded) {
            startLocationSharingIfReady();
        }
    }

    @Override
    protected void onPause() {
        arrivalResumed = false;
        btnCloseRoom.removeCallbacks(updateCloseRoomCountdown);
        super.onPause();

        if (shareSession != null) {
            shareSession.stop();
        }

        if (mapView != null) {
            mapView.pause();
        }
    }

    @Override
    protected void onDestroy() {

        isRoomEnded = true;

        if (shareSession != null) {
            shareSession.stop();
        }

        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }

        if (mapView != null) {
            mapView.finish();
        }

        super.onDestroy();
    }
}
