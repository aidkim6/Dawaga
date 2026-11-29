package com.example.dawaga;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.google.firebase.firestore.FirebaseFirestore;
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

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Locale;
import java.util.Map;

public class MainActivity extends AppCompatActivity {

    private MapView mapView;
    private DawagaFirebaseManager firebaseManager;
    private String currentRoomCode = "TEST01";

    private static final String TAG = "SoyeonAccountTimer";
    private static final long TEN_MINUTES_MILLIS = 10 * 60 * 1000L;

    private SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener photoListener = (preferences, key) -> {
        if (ProfilePhoto.REVISION.equals(key)) refreshProfilePhoto();
    };
    private CountDownTimer countDownTimer;

    private TextView tvAuthStatus, tvUserInfo, tvTimer;
    private EditText etNickname, etRoomCode;

    private LinearLayout cardEmptyPromise;
    private LinearLayout layoutActivePromiseList;

    private final ActivityResultLauncher<Intent> createPromiseLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            Intent data = result.getData();
                            String title = data.getStringExtra("promise_title");
                            String date = data.getStringExtra("promise_date");
                            String time = data.getStringExtra("promise_time");
                            String place = data.getStringExtra("promise_place");
                            String roomCode = data.getStringExtra("room_code");

                            savePromiseToPrefs(roomCode, title, date, time, place);
                            addActivePromiseCard(title, date, time, place, roomCode);
                            if (data.getBooleanExtra("open_waiting", false)) {
                                openPromiseWaiting(data);
                            }
                        }
                    }
            );

    private final ActivityResultLauncher<Intent> joinPromiseLauncher =
            registerForActivityResult(
                    new ActivityResultContracts.StartActivityForResult(),
                    result -> {
                        if (result.getResultCode() == RESULT_OK && result.getData() != null) {
                            Intent data = result.getData();
                            String title = data.getStringExtra("promise_title");
                            String date = data.getStringExtra("promise_date");
                            String time = data.getStringExtra("promise_time");
                            String place = data.getStringExtra("promise_place");
                            String roomCode = data.getStringExtra("room_code");

                            savePromiseToPrefs(roomCode, title, date, time, place);
                            addActivePromiseCard(title, date, time, place, roomCode);
                            if (data.getBooleanExtra("open_waiting", false)) {
                                openPromiseWaiting(data);
                            }
                        }
                    }
            );

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);

        KakaoMapSdk.init(this, BuildConfig.KAKAO_NATIVE_APP_KEY);
        setContentView(R.layout.activity_main);

        firebaseManager = new DawagaFirebaseManager();

        mapView = findViewById(R.id.map_view);
        mapView.start(new MapLifeCycleCallback() {
            @Override
            public void onMapDestroy() {
                Log.d("KakaoMapTest", "onMapDestroy: 지도가 종료되었습니다.");
            }

            @Override
            public void onMapError(Exception error) {
                Log.e("KakaoMapTest", "onMapError 발생: " + error.getMessage(), error);
                Toast.makeText(MainActivity.this, "지도 인증 오류: " + error.getMessage(), Toast.LENGTH_LONG).show();
            }
        }, new KakaoMapReadyCallback() {
            @Override
            public void onMapReady(@NonNull KakaoMap kakaoMap) {
                Log.d("KakaoMapTest", "onMapReady: 카카오맵 연동 성공!");
                addDestinationPin(kakaoMap, 37.5926, 127.0164, "약속 장소");
                startListeningRoom(currentRoomCode);
            }
        });

        Button btnCreateRoomMain = findViewById(R.id.btn_create_room);
        Button btnSimulateMove = findViewById(R.id.btn_simulate_move);

        if (btnCreateRoomMain != null) {
            btnCreateRoomMain.setOnClickListener(v -> {
                long meetTime = System.currentTimeMillis() + 3600000;
                String hostId = getSharedPreferences(
                        "DawagaPrefs", MODE_PRIVATE
                ).getString("userId", null);

                if (hostId == null) {
                    Toast.makeText(this, "먼저 닉네임을 등록해주세요.", Toast.LENGTH_SHORT).show();
                    return;
                }

                firebaseManager.createRoom(
                        "성신여대 모임",
                        37.5926,
                        127.0164,
                        meetTime,
                        hostId,
                        new DawagaFirebaseManager.OnRoomCallback() {
                    @Override
                    public void onSuccess(Map<String, Object> roomData) {
                        currentRoomCode = (String) roomData.get("roomCode");
                        Toast.makeText(MainActivity.this, "방 생성 성공! 코드: " + currentRoomCode, Toast.LENGTH_SHORT).show();
                        startListeningRoom(currentRoomCode);
                    }

                    @Override
                    public void onFailure(Exception e) {
                        Toast.makeText(MainActivity.this, "방 생성 실패: " + e.getMessage(), Toast.LENGTH_SHORT).show();
                    }
                });
            });
        }

        if (btnSimulateMove != null) {
            btnSimulateMove.setOnClickListener(v -> {
                double mockLat = 37.5900;
                double mockLng = 127.0150;

                firebaseManager.updateMyLocation(
                        currentRoomCode,
                        "user_yewon",
                        "이예원(시뮬)",
                        mockLat,
                        mockLng,
                        false
                );
                Toast.makeText(MainActivity.this, "시뮬레이터 위치 전송 완료!", Toast.LENGTH_SHORT).show();
            });
        }

        initHomePromiseFlow();
        initSoyeonAccountAndTimer();
    }

    private void initHomePromiseFlow() {
        findViewById(R.id.card_hero_nickname).setOnClickListener(
                v -> startActivity(new Intent(this, ProfileActivity.class)));
        cardEmptyPromise = findViewById(R.id.card_empty_promise);
        layoutActivePromiseList = findViewById(R.id.layout_active_promise_list);

        if (cardEmptyPromise != null && layoutActivePromiseList != null) {
            if (layoutActivePromiseList.getChildCount() == 0) {
                cardEmptyPromise.setVisibility(View.VISIBLE);
                layoutActivePromiseList.setVisibility(View.GONE);
            }
        }

        LinearLayout cardCreatePromise = findViewById(R.id.card_create_promise);
        if (cardCreatePromise != null) {
            cardCreatePromise.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, CreatePromiseActivity.class);
                createPromiseLauncher.launch(intent);
            });
        }

        LinearLayout cardJoinPromise = findViewById(R.id.card_join_by_code);
        if (cardJoinPromise != null) {
            cardJoinPromise.setOnClickListener(v -> {
                Intent intent = new Intent(MainActivity.this, JoinPromiseActivity.class);
                joinPromiseLauncher.launch(intent);
            });
        }
    }

    private void openPromiseWaiting(Intent data) {
        startActivity(new Intent(this, PromiseWaitingActivity.class).putExtras(data));
    }

    private void addActivePromiseCard(String title, String date, String time, String place, String roomCode) {
        if (cardEmptyPromise != null) {
            cardEmptyPromise.setVisibility(View.GONE);
        }
        if (layoutActivePromiseList == null) {
            return;
        }
        layoutActivePromiseList.setVisibility(View.VISIBLE);

        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (20 * density);
        int padV = (int) (18 * density);
        int marginBottom = (int) (12 * density);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackgroundResource(R.drawable.bg_home_card);
        card.setPadding(padH, padV, padH, padV);
        card.setClickable(true);
        card.setFocusable(true);

        LinearLayout.LayoutParams cardParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        cardParams.bottomMargin = marginBottom;
        card.setLayoutParams(cardParams);

        LinearLayout topRow = new LinearLayout(this);
        topRow.setOrientation(LinearLayout.HORIZONTAL);
        topRow.setGravity(Gravity.CENTER_VERTICAL);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(16f);
        tvTitle.setTextColor(Color.parseColor("#0F172A"));
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setLayoutParams(new LinearLayout.LayoutParams(
                0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f));

        TextView tvBadge = new TextView(this);
        tvBadge.setText("대기 중");
        tvBadge.setTextSize(12f);
        tvBadge.setTextColor(Color.parseColor("#475569"));
        tvBadge.setTypeface(null, Typeface.BOLD);
        tvBadge.setBackgroundResource(R.drawable.bg_badge_soft_blue);
        tvBadge.setPadding((int) (14 * density), (int) (6 * density),
                (int) (14 * density), (int) (6 * density));

        topRow.addView(tvTitle);
        topRow.addView(tvBadge);

        TextView tvMeta = new TextView(this);
        tvMeta.setText(date + " " + time + " · " + place);
        tvMeta.setTextSize(13f);
        tvMeta.setTextColor(Color.parseColor("#64748B"));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metaParams.topMargin = (int) (8 * density);
        tvMeta.setLayoutParams(metaParams);

        card.addView(topRow);
        card.addView(tvMeta);


        card.setOnClickListener(v -> {

            if (roomCode == null || roomCode.trim().isEmpty()) {
                Toast.makeText(
                        MainActivity.this,
                        "약속 코드를 확인할 수 없습니다.",
                        Toast.LENGTH_SHORT
                ).show();
                return;
            }

            String safeRoomCode = roomCode.trim().toUpperCase(Locale.ROOT);

            FirebaseFirestore.getInstance()
                    .collection("rooms")
                    .document(safeRoomCode)
                    .get()
                    .addOnSuccessListener(snapshot -> {

                        if (!snapshot.exists()) {
                            Toast.makeText(
                                    MainActivity.this,
                                    "약속 정보를 찾을 수 없습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                            return;
                        }

                        String status = snapshot.getString("status");

                        if ("ACTIVE".equals(status)) {

                            Intent intent = new Intent(
                                    MainActivity.this,
                                    PromiseWaitingActivity.class
                            );

                            intent.putExtra("promise_title", title);
                            intent.putExtra("promise_date", date);
                            intent.putExtra("promise_time", time);
                            intent.putExtra("promise_place", place);
                            intent.putExtra("room_code", safeRoomCode);

                            startActivity(intent);

                        } else if (
                                "CLOSED".equals(status)
                                        || "CLOSING".equals(status)
                                        || "EXPIRED".equals(status)
                        ) {

                            Intent intent = new Intent(
                                    MainActivity.this,
                                    ArrivalResultActivity.class
                            );

                            intent.putExtra("ROOM_CODE", safeRoomCode);

                            startActivity(intent);

                        } else {
                            Toast.makeText(
                                    MainActivity.this,
                                    "약속 상태를 확인할 수 없습니다.",
                                    Toast.LENGTH_SHORT
                            ).show();
                        }

                    })
                    .addOnFailureListener(e -> {

                        Log.e("DawagaRoom", "약속 상태 조회 실패", e);

                        Toast.makeText(
                                MainActivity.this,
                                "약속 정보를 불러오지 못했습니다.",
                                Toast.LENGTH_SHORT
                        ).show();

                    });
        });
        layoutActivePromiseList.addView(card);
    }


        private void startListeningRoom(String roomCode) {
        firebaseManager.listenRoomMembers(roomCode, members -> {
            Log.d("DawagaFirebase", "실시간 멤버 수신 완료! 인원수: " + members.size() + " / 데이터: " + members);
        });
    }

    public void addDestinationPin(KakaoMap kakaoMap, double destLat, double destLng, String placeName) {
        LatLng destPos = LatLng.from(destLat, destLng);

        LabelStyles styles = kakaoMap.getLabelManager()
                .addLabelStyles(LabelStyles.from(
                        LabelStyle.from(R.mipmap.ic_launcher)
                                .setTextStyles(24, Color.BLACK)
                ));

        LabelOptions options = LabelOptions.from(destPos)
                .setStyles(styles)
                .setTexts(new LabelTextBuilder().setTexts(placeName));

        LabelLayer layer = kakaoMap.getLabelManager().getLayer();
        if (layer != null) {
            layer.addLabel(options);
        }

        kakaoMap.moveCamera(CameraUpdateFactory.newCenterPosition(destPos, 16));
    }

    private void initSoyeonAccountAndTimer() {
        tvAuthStatus = findViewById(R.id.tv_soyeon_auth_status);
        tvUserInfo = findViewById(R.id.tv_soyeon_user_info);
        etNickname = findViewById(R.id.et_soyeon_nickname);
        Button btnRegister = findViewById(R.id.btn_soyeon_register);
        Button btnRename = findViewById(R.id.btn_soyeon_rename);

        Button btnCreateRoomSoyeon = findViewById(R.id.btn_soyeon_create_room);
        etRoomCode = findViewById(R.id.et_soyeon_room_code);
        Button btnJoinRoom = findViewById(R.id.btn_soyeon_join_room);

        Button btnFastTimer = findViewById(R.id.btn_soyeon_fast_timer);
        tvTimer = findViewById(R.id.tv_soyeon_timer);

        prefs = getSharedPreferences("DawagaPrefs", MODE_PRIVATE);

        loadSavedUserProfile();


        if (btnRegister != null) {
            btnRegister.setOnClickListener(v -> {
                String nickname = etNickname.getText().toString().trim();

                if (nickname.isEmpty()) {
                    tvUserInfo.setText("등록할 닉네임을 입력해주세요.");
                    return;
                }

                firebaseManager.registerUser(
                        MainActivity.this,
                        nickname,
                        new DawagaFirebaseManager.OnUserRegisteredListener() {
                            @Override
                            public void onSuccess(String userId, String savedNickname) {
                                prefs.edit()
                                        .putString("userId", userId)
                                        .putString("nickname", savedNickname)
                                        .apply();

                                loadSavedUserProfile();

                                Log.d(TAG, "신규 등록 -> userId: "
                                        + userId + ", nickname: " + savedNickname);
                            }

                            @Override
                            public void onFailure(Exception e) {
                                tvUserInfo.setText("등록 실패: " + e.getMessage());
                                Log.e(TAG, "등록 실패", e);
                            }
                        }
                );
            });
        }


        if (btnRename != null) {
            btnRename.setOnClickListener(v -> {
                String currentUserId = prefs.getString("userId", null);
                if (currentUserId == null) {
                    tvUserInfo.setText("먼저 [1. 닉네임 등록]으로 계정을 생성해주세요.");
                    return;
                }

                String newNickname = etNickname.getText().toString().trim();
                if (newNickname.isEmpty()) {
                    tvUserInfo.setText("수정할 닉네임을 입력해주세요.");
                    return;
                }

                FirebaseFirestore.getInstance()
                        .collection("users")
                        .document(currentUserId)
                        .update("nickname", newNickname)
                        .addOnSuccessListener(aVoid -> {
                            prefs.edit().putString("nickname", newNickname).apply();
                            updateNicknameInJoinedRooms(currentUserId, newNickname);
                            loadSavedUserProfile();
                            Log.d(TAG, "닉네임 수정 완료");
                        })
                        .addOnFailureListener(e -> {
                            tvUserInfo.setText("닉네임 수정 실패: " + e.getMessage());
                        });
            });
        }

        if (btnCreateRoomSoyeon != null) {
            btnCreateRoomSoyeon.setOnClickListener(v -> {
                long defaultMeetTime = System.currentTimeMillis() + TEN_MINUTES_MILLIS;
                String hostId = prefs.getString("userId", null);

                if (hostId == null) {
                    Toast.makeText(this, "먼저 닉네임을 등록해주세요.", Toast.LENGTH_SHORT).show();
                    return;
                }

                firebaseManager.createRoom(
                        "성신여대 모임",
                        37.5926,
                        127.0164,
                        defaultMeetTime,
                        hostId,
                        new DawagaFirebaseManager.OnRoomCallback() {
                    @Override
                    public void onSuccess(Map<String, Object> roomData) {
                        String roomCode = (String) roomData.get("roomCode");
                        if (etRoomCode != null) {
                            etRoomCode.setText(roomCode);
                        }
                        currentRoomCode = roomCode;
                        startListeningRoom(roomCode);
                        Log.d(TAG, "초대용 방 코드 생성 완료: " + roomCode);
                    }

                    @Override
                    public void onFailure(Exception e) {
                        Log.e(TAG, "방 생성 실패", e);
                    }
                });
            });
        }

        if (btnJoinRoom != null) {
            btnJoinRoom.setOnClickListener(v -> {
                // 추후 방 검증 로직 연결
            });
        }

        if (btnFastTimer != null) {
            btnFastTimer.setOnClickListener(v -> {
                String code = (etRoomCode != null) ? etRoomCode.getText().toString().trim() : "";
                if (code.isEmpty()) code = "TEST01";
                startCountdownTimer(5000L, code);
            });
        }
    }

    private void updateNicknameInJoinedRooms(String userId, String newNickname) {
        try {
            String raw = prefs.getString("saved_promises", "[]");
            JSONArray arr = new JSONArray(raw);
            for (int i = 0; i < arr.length(); i++) {
                String code = arr.getJSONObject(i).optString("room_code");
                if (!code.isEmpty()) {
                    FirebaseFirestore.getInstance()
                            .collection("rooms").document(code)
                            .collection("members").document(userId)
                            .update("nickname", newNickname);
                }
            }
        } catch (Exception ignored) {
        }
    }

    private void loadSavedUserProfile() {
        String savedUserId = prefs.getString("userId", null);
        String savedNickname = prefs.getString("nickname", null);
        if (savedUserId != null && savedNickname != null) {
            if (tvAuthStatus != null) tvAuthStatus.setText("익명 로그인 상태: 인증됨 (" + savedUserId + ")");
            if (tvUserInfo != null) tvUserInfo.setText(savedNickname);
            if (etNickname != null) etNickname.setText(savedNickname);
        } else {
            if (tvAuthStatus != null) tvAuthStatus.setText("익명 로그인 상태: 미등록");
            if (tvUserInfo != null) tvUserInfo.setText("내 닉네임");
        }
    }

    private void savePromiseToPrefs(String code, String title, String date, String time, String place) {
        if (code == null || code.trim().isEmpty()) return;
        SharedPreferences p = getSharedPreferences("DawagaPrefs", MODE_PRIVATE);
        try {
            String raw = p.getString("saved_promises", "[]");
            JSONArray arr = new JSONArray(raw);
            JSONArray updated = new JSONArray();

            JSONObject newItem = new JSONObject();
            newItem.put("room_code", code.trim().toUpperCase(Locale.ROOT));
            newItem.put("promise_title", title != null ? title : "약속");
            newItem.put("promise_date", date != null ? date : "");
            newItem.put("promise_time", time != null ? time : "");
            newItem.put("promise_place", place != null ? place : "");
            updated.put(newItem);

            for (int i = 0; i < arr.length(); i++) {
                JSONObject obj = arr.getJSONObject(i);
                if (!code.equalsIgnoreCase(obj.optString("room_code"))) {
                    updated.put(obj);
                }
            }
            p.edit().putString("saved_promises", updated.toString()).apply();
        } catch (Exception ignored) {
        }
    }

    private void loadSavedPromises() {

        Log.d("DawagaLoad", "loadSavedPromises 실행됨");

        if (layoutActivePromiseList == null || cardEmptyPromise == null) {
            Log.e("DawagaLoad", "화면 레이아웃 연결 실패!");
            return;
        }

        SharedPreferences p = getSharedPreferences("DawagaPrefs", MODE_PRIVATE);

        try {
            String raw = p.getString("saved_promises", "[]");
            JSONArray arr = new JSONArray(raw);

            Log.d("DawagaLoad",
                    "저장된 약속 개수: " + arr.length());

            layoutActivePromiseList.removeAllViews();

            if (arr.length() == 0) {
                cardEmptyPromise.setVisibility(View.VISIBLE);
                layoutActivePromiseList.setVisibility(View.GONE);
                return;
            }

            cardEmptyPromise.setVisibility(View.GONE);
            layoutActivePromiseList.setVisibility(View.VISIBLE);

            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject obj = arr.getJSONObject(i);

                String title = obj.optString("promise_title");
                String date = obj.optString("promise_date");
                String time = obj.optString("promise_time");
                String place = obj.optString("promise_place");
                String roomCode = obj.optString("room_code");

                Log.d("DawagaLoad", "카드 추가: " + title);

                addActivePromiseCard(
                        title,
                        date,
                        time,
                        place,
                        roomCode
                );

                Log.d("DawagaLoad",
                        "현재 카드 개수: " + layoutActivePromiseList.getChildCount());
            }

            Log.d("DawagaLoad",
                    "최종 카드 개수: " + layoutActivePromiseList.getChildCount());

        } catch (Exception e) {
            Log.e("DawagaLoad", "약속 목록 불러오기 실패", e);
        }
    }

    private void startCountdownTimer(long durationMillis, String roomCode) {
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }

        countDownTimer = new CountDownTimer(durationMillis, 1000) {
            @Override
            public void onTick(long millisUntilFinished) {
                long minutes = (millisUntilFinished / 1000) / 60;
                long seconds = (millisUntilFinished / 1000) % 60;
                if (tvTimer != null) {
                    tvTimer.setText(String.format(Locale.getDefault(), "남은 시간: %02d:%02d", minutes, seconds));
                }
            }

            @Override
            public void onFinish() {
                if (tvTimer != null) {
                    tvTimer.setText("00:00 - 타이머 종료! 화면 자동 전환");
                }
                navigateToMapScreen(roomCode);
            }
        }.start();
    }

    private void navigateToMapScreen(String roomCode) {
        String userId = prefs.getString("userId", "user_guest");
        String nickname = prefs.getString("nickname", "게스트");

        Log.d(TAG, "자동 화면 전환 실행 -> roomCode: " + roomCode + ", userId: " + userId + ", nickname: " + nickname);

        Intent intent = new Intent(MainActivity.this, MainActivity.class);
        intent.putExtra("roomCode", roomCode);
        intent.putExtra("userId", userId);
        intent.putExtra("nickname", nickname);
        intent.putExtra("isAutoEntered", true);
        startActivity(intent);
        finish();
    }

    private void refreshProfilePhoto() {
        ImageView profilePhoto = findViewById(R.id.home_profile_photo);
        if (profilePhoto != null) ProfilePhoto.show(profilePhoto);
    }

    @Override
    protected void onStart() {
        super.onStart();
        if (prefs != null) prefs.registerOnSharedPreferenceChangeListener(photoListener);
        refreshProfilePhoto();
    }

    @Override
    protected void onStop() {
        if (prefs != null) prefs.unregisterOnSharedPreferenceChangeListener(photoListener);
        super.onStop();
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (prefs != null) loadSavedUserProfile();
        loadSavedPromises();
        if (mapView != null) mapView.resume();
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (mapView != null) mapView.pause();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (countDownTimer != null) {
            countDownTimer.cancel();
        }
        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }
    }
}