package com.example.dawaga;

import android.content.Intent;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Bundle;
import android.os.CountDownTimer;
import android.text.format.DateFormat;
import android.text.TextUtils;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.EditText;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.OnBackPressedCallback;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;
import androidx.constraintlayout.widget.ConstraintLayout;

import com.example.dawaga.location.LocationRules;
import com.example.dawaga.location.ShareCountdown;
import com.google.android.gms.tasks.Task;
import com.google.android.gms.tasks.Tasks;
import com.google.firebase.firestore.DocumentSnapshot;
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

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

public class MainActivity extends AppCompatActivity {

    private MapView mapView;
    private DawagaFirebaseManager firebaseManager;
    private String currentRoomCode = "TEST01";

    private static final String TAG = "SoyeonAccountTimer";
    private static final long TEN_MINUTES_MILLIS = 10 * 60 * 1000L;
    private static final int HOME_PROMISE_LIMIT = 3;
    private static final int[] HOME_HEADER_VIEWS = {R.id.home_wordmark, R.id.tv_home_subtitle,
            R.id.card_hero_nickname, R.id.card_create_promise, R.id.card_join_by_code,
            R.id.tv_active_promises_header, R.id.tv_past_promises};

    private SharedPreferences prefs;
    private final SharedPreferences.OnSharedPreferenceChangeListener photoListener = (preferences, key) -> {
        if (ProfilePhoto.REVISION.equals(key)) refreshProfilePhoto();
    };
    private CountDownTimer countDownTimer;

    private TextView tvAuthStatus, tvUserInfo, tvTimer;
    private EditText etNickname, etRoomCode;

    private LinearLayout cardEmptyPromise;
    private LinearLayout layoutActivePromiseList;
    private boolean showingAllPromises;
    private boolean showingPastPromises = false;
    private int homeScrollY;
    private final OnBackPressedCallback closeAllPromises = new OnBackPressedCallback(false) {
        @Override
        public void handleOnBackPressed() {
            showAllPromises(false);
        }
    };
    private int promiseLoadVersion;
    private final Runnable refreshPromiseBadges = this::loadSavedPromises;
    private record PromiseCard(LinearLayout view, TextView title, TextView details, TextView badge, String place) {}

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
                            loadSavedPromises();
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
                            loadSavedPromises();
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
        getOnBackPressedDispatcher().addCallback(this, closeAllPromises);
        if (savedInstanceState != null && savedInstanceState.getBoolean("show_all_promises")) {
            homeScrollY = savedInstanceState.getInt("home_scroll_y");
            updatePromisePage(true);
        }
        initSoyeonAccountAndTimer();
    }

    private void initHomePromiseFlow() {
        findViewById(R.id.card_hero_nickname).setOnClickListener(
                v -> startActivity(new Intent(this, ProfileActivity.class)));
        cardEmptyPromise = findViewById(R.id.card_empty_promise);
        layoutActivePromiseList = findViewById(R.id.layout_active_promise_list);
        findViewById(R.id.btn_more_promises).setOnClickListener(v -> showAllPromises(true));
        findViewById(R.id.btn_all_promises_back).setOnClickListener(v -> showAllPromises(false));

        // 지난 약속 보기 클릭
        findViewById(R.id.tv_past_promises).setOnClickListener(v -> {
            showingPastPromises = true;
            showingAllPromises = true;

            updatePromisePage(true);
            loadSavedPromises();

            ScrollView scroll = findViewById(R.id.scroll_home);
            scroll.post(() -> scroll.scrollTo(0, 0));
        });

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

    private void showAllPromises(boolean all) {
        ScrollView scroll = findViewById(R.id.scroll_home);

        if (all) {
            homeScrollY = scroll.getScrollY();
        }

        showingPastPromises = false;

        updatePromisePage(all);
        loadSavedPromises();

        scroll.post(() -> scroll.scrollTo(0, all ? 0 : homeScrollY));
    }

    private void updatePromisePage(boolean all) {
        showingAllPromises = all;
        closeAllPromises.setEnabled(all);

        for (int id : HOME_HEADER_VIEWS) {
            findViewById(id).setVisibility(
                    all ? View.GONE : View.VISIBLE
            );
        }

        findViewById(R.id.layout_all_promises_header)
                .setVisibility(all ? View.VISIBLE : View.GONE);

        TextView title = findViewById(R.id.tv_all_promises_title);

        if (title != null) {
            title.setText(
                    showingPastPromises ? "지난 약속" : "참여 중인 약속"
            );
        }

        updatePromiseListVisibility();
    }

    private void updatePromiseListVisibility() {
        int count = layoutActivePromiseList.getChildCount();
        cardEmptyPromise.setVisibility(count == 0 ? View.VISIBLE : View.GONE);
        layoutActivePromiseList.setVisibility(count == 0 ? View.GONE : View.VISIBLE);
        findViewById(R.id.btn_more_promises).setVisibility(
                !showingAllPromises && count > HOME_PROMISE_LIMIT ? View.VISIBLE : View.GONE);
        for (int i = 0; i < count; i++) {
            layoutActivePromiseList.getChildAt(i).setVisibility(
                    showingAllPromises || i < HOME_PROMISE_LIMIT ? View.VISIBLE : View.GONE);
        }
    }

    @Override
    protected void onSaveInstanceState(@NonNull Bundle state) {
        state.putBoolean("show_all_promises", showingAllPromises);
        state.putInt("home_scroll_y", homeScrollY);
        super.onSaveInstanceState(state);
    }

    private void openPromiseWaiting(Intent data) {
        startActivity(new Intent(this, PromiseWaitingActivity.class).putExtras(data));
    }

    private PromiseCard addActivePromiseCard(String title, String date, String time, String place, String roomCode) {
        float density = getResources().getDisplayMetrics().density;
        int padH = (int) (20 * density);
        int padV = (int) (18 * density);
        int marginBottom = (int) (12 * density);

        LinearLayout card = new LinearLayout(this);
        card.setOrientation(LinearLayout.HORIZONTAL);
        card.setGravity(Gravity.CENTER_VERTICAL);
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

        ConstraintLayout topRow = new ConstraintLayout(this);

        TextView tvTitle = new TextView(this);
        tvTitle.setText(title);
        tvTitle.setTextSize(16f);
        tvTitle.setTextColor(Color.parseColor("#0F172A"));
        tvTitle.setTypeface(null, Typeface.BOLD);
        tvTitle.setId(View.generateViewId());
        tvTitle.setMaxLines(1);
        tvTitle.setEllipsize(TextUtils.TruncateAt.END);

        TextView tvBadge = new TextView(this);
        tvBadge.setId(View.generateViewId());
        tvBadge.setText("대기 중");
        tvBadge.setTextSize(12f);
        tvBadge.setTextColor(getColor(R.color.promise_picker_accent));
        tvBadge.setTypeface(null, Typeface.BOLD);
        tvBadge.setBackgroundResource(R.drawable.bg_badge_soft_blue);
        tvBadge.setPadding((int) (14 * density), (int) (6 * density),
                (int) (14 * density), (int) (6 * density));

        ConstraintLayout.LayoutParams titleParams = new ConstraintLayout.LayoutParams(-2, -2);
        titleParams.startToStart = ConstraintLayout.LayoutParams.PARENT_ID;
        titleParams.endToStart = tvBadge.getId();
        titleParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
        titleParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        titleParams.constrainedWidth = true;
        titleParams.horizontalChainStyle = ConstraintLayout.LayoutParams.CHAIN_PACKED;
        titleParams.horizontalBias = 0f;
        topRow.addView(tvTitle, titleParams);

        ConstraintLayout.LayoutParams badgeParams = new ConstraintLayout.LayoutParams(-2, -2);
        badgeParams.startToEnd = tvTitle.getId();
        badgeParams.endToEnd = ConstraintLayout.LayoutParams.PARENT_ID;
        badgeParams.topToTop = ConstraintLayout.LayoutParams.PARENT_ID;
        badgeParams.bottomToBottom = ConstraintLayout.LayoutParams.PARENT_ID;
        badgeParams.setMarginStart(Math.round(8 * density));
        topRow.addView(tvBadge, badgeParams);

        TextView tvMeta = new TextView(this);
        String dateTime = (date + " " + time).trim();
        tvMeta.setText(dateTime.isEmpty() ? place : place.isEmpty() ? dateTime : dateTime + " · " + place);
        tvMeta.setTextSize(13f);
        tvMeta.setTextColor(Color.parseColor("#64748B"));
        LinearLayout.LayoutParams metaParams = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.WRAP_CONTENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
        );
        metaParams.topMargin = (int) (8 * density);
        tvMeta.setLayoutParams(metaParams);

        LinearLayout details = new LinearLayout(this);
        details.setOrientation(LinearLayout.VERTICAL);
        details.addView(topRow);
        details.addView(tvMeta);
        card.addView(details, new LinearLayout.LayoutParams(0, -2, 1f));

        ImageView chevron = new ImageView(this);
        chevron.setImageResource(R.drawable.ic_chevron_end);
        chevron.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        int chevronSize = Math.round(20 * density);
        LinearLayout.LayoutParams chevronParams = new LinearLayout.LayoutParams(chevronSize, chevronSize);
        chevronParams.setMarginStart(Math.round(12 * density));
        card.addView(chevron, chevronParams);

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

                            String currentTitle = snapshot.getString("roomName");
                            intent.putExtra("promise_title", currentTitle == null ? title : currentTitle);
                            intent.putExtra("promise_date", date);
                            intent.putExtra("promise_time", time);
                            intent.putExtra("promise_place", roomPlace(snapshot, place));
                            intent.putExtra("room_code", safeRoomCode);
                            Long meetTime = snapshot.getLong("meetTime");
                            if (meetTime != null) intent.putExtra("meet_time", meetTime.longValue());
                            Double latitude = snapshot.getDouble("destLatitude");
                            Double longitude = snapshot.getDouble("destLongitude");
                            if (latitude != null && longitude != null) {
                                intent.putExtra("dest_lat", latitude.doubleValue());
                                intent.putExtra("dest_lng", longitude.doubleValue());
                            }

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
        return new PromiseCard(card, tvTitle, tvMeta, tvBadge, place);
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

    static void removeSavedPromise(android.content.Context context, String roomCode) {
        SharedPreferences prefs = context.getSharedPreferences("DawagaPrefs", MODE_PRIVATE);
        try {
            JSONArray saved = new JSONArray(prefs.getString("saved_promises", "[]"));
            for (int i = saved.length() - 1; i >= 0; i--) {
                JSONObject promise = saved.optJSONObject(i);
                if (promise != null && roomCode.equalsIgnoreCase(promise.optString("room_code").trim())) {
                    saved.remove(i);
                }
            }
            prefs.edit().putString("saved_promises", saved.toString()).apply();
        } catch (org.json.JSONException e) {
            Log.e(TAG, "저장된 약속 삭제 실패", e);
        }
    }

    private void loadSavedPromises() {
        if (layoutActivePromiseList == null) return;
        layoutActivePromiseList.removeCallbacks(refreshPromiseBadges);
        int loadVersion = ++promiseLoadVersion;
        layoutActivePromiseList.removeAllViews();
        SharedPreferences p = getSharedPreferences("DawagaPrefs", MODE_PRIVATE);
        List<PromiseCard> cards = new ArrayList<>();
        List<Task<DocumentSnapshot>> rooms = new ArrayList<>();

        try {
            JSONArray arr = new JSONArray(p.getString("saved_promises", "[]"));
            for (int i = arr.length() - 1; i >= 0; i--) {
                JSONObject obj = arr.optJSONObject(i);
                if (obj == null) continue;
                String roomCode = obj.optString("room_code").trim().toUpperCase(Locale.ROOT);
                if (roomCode.isEmpty() || roomCode.contains("/")) continue;
                PromiseCard card = addActivePromiseCard(obj.optString("promise_title", "약속"),
                        obj.optString("promise_date"), obj.optString("promise_time"),
                        obj.optString("promise_place"), roomCode);
                cards.add(card);
                rooms.add(FirebaseFirestore.getInstance().collection("rooms").document(roomCode).get());
            }
        } catch (Exception e) {
            Log.e("DawagaLoad", "약속 목록 불러오기 실패", e);
        }
        updatePromiseListVisibility();
        if (rooms.isEmpty()) return;

        Tasks.whenAllComplete(rooms).addOnSuccessListener(this, ignored -> {
            if (loadVersion != promiseLoadVersion) return;
            long now = System.currentTimeMillis();
            Map<PromiseCard, Long> meetingTimes = new HashMap<>();
            Set<PromiseCard> endedCards = new HashSet<>();
            Calendar tomorrow = Calendar.getInstance();
            tomorrow.add(Calendar.DAY_OF_YEAR, 1);
            tomorrow.set(Calendar.HOUR_OF_DAY, 0);
            tomorrow.set(Calendar.MINUTE, 0);
            tomorrow.set(Calendar.SECOND, 0);
            tomorrow.set(Calendar.MILLISECOND, 0);
            long nextBadgeUpdate = tomorrow.getTimeInMillis();
            for (int i = 0; i < rooms.size(); i++) {
                Task<DocumentSnapshot> task = rooms.get(i);
                if (!task.isSuccessful()) continue;
                DocumentSnapshot room = task.getResult();
                PromiseCard card = cards.get(i);
                if (!room.exists() && !room.getMetadata().isFromCache() && !room.getMetadata().hasPendingWrites()) {
                    removeSavedPromise(this, room.getId());
                    cards.set(i, null);
                    continue;
                }
                String status = room.getString("status");
                Long meetTime = room.getLong("meetTime");
                if (meetTime != null && meetTime > 0) {
                    meetingTimes.put(card, meetTime);
                    updatePromiseDetails(card, room, meetTime);
                }
                if ("CLOSED".equals(status) || "CLOSING".equals(status) || "EXPIRED".equals(status)) {
                    card.badge().setText("종료");
                    card.badge().setBackgroundTintList(
                            android.content.res.ColorStateList.valueOf(Color.parseColor("#E5E7EB"))
                    );
                    card.badge().setTextColor(Color.parseColor("#252525"));
                    endedCards.add(card);
                    continue;
                }
                if (!"ACTIVE".equals(status)) continue;
                if (meetTime == null || meetTime <= 0) continue;
                if (meetTime <= now) {
                    boolean ended = LocationRules.isShareEnded(now, meetTime);
                    card.badge().setText(ended ? "종료" : "진행 중");

                    if (ended) {

                        // Firestore 자동 종료 요청
                        firebaseManager.autoCloseRoomAfterExpiration(room.getId());

                        card.badge().setBackgroundTintList(
                                android.content.res.ColorStateList.valueOf(
                                        Color.parseColor("#E5E7EB")
                                )
                        );
                        card.badge().setTextColor(Color.parseColor("#252525"));
                        endedCards.add(card);
                    } else {
                        nextBadgeUpdate = Math.min(nextBadgeUpdate, LocationRules.shareEndMillis(meetTime));
                    }
                } else {
                    card.badge().setText(ShareCountdown.formatDayBadge(now, meetTime));
                    nextBadgeUpdate = Math.min(nextBadgeUpdate, meetTime);
                }
            }
            // 진행 중인 약속과 지난 약속 분리
            List<PromiseCard> activeCards = new ArrayList<>();
            List<PromiseCard> pastCards = new ArrayList<>();

            for (PromiseCard card : cards) {
                if (card == null) continue;
                if (endedCards.contains(card)) {
                    pastCards.add(card);
                } else {
                    activeCards.add(card);
                }
            }

// 약속 시간순 정렬
            Comparator<PromiseCard> order = Comparator.comparingLong(
                    (PromiseCard card) -> meetingTimes.getOrDefault(card, Long.MAX_VALUE)
            ).reversed();

            activeCards.sort(order);
            pastCards.sort(order);

// 현재 화면에 맞는 목록 선택
            List<PromiseCard> displayCards =
                    showingPastPromises ? pastCards : activeCards;

// 화면 갱신
            layoutActivePromiseList.removeAllViews();

            for (PromiseCard card : displayCards) {
                layoutActivePromiseList.addView(card.view());
            }

            updatePromiseListVisibility();

// 진행 중인 약속 화면에서만 타이머 갱신
            layoutActivePromiseList.removeCallbacks(refreshPromiseBadges);

            if (!showingPastPromises) {
                layoutActivePromiseList.postDelayed(
                        refreshPromiseBadges,
                        Math.max(1L, nextBadgeUpdate - System.currentTimeMillis())
                );
            }
        });
    }

    private static String roomPlace(DocumentSnapshot room, String savedPlace) {
        String place = room.getString("place");
        return place == null || place.trim().isEmpty() ? savedPlace : place.trim();
    }

    private void updatePromiseDetails(PromiseCard card, DocumentSnapshot room, long meetTime) {
        String name = room.getString("roomName");
        if (name != null && !name.trim().isEmpty()) card.title().setText(name);
        Date meeting = new Date(meetTime);
        String day = DateFormat.format("M월 d일 (EEE)", meeting).toString();
        String time = DateFormat.getTimeFormat(this).format(meeting);
        String place = roomPlace(room, card.place());
        card.details().setText(day + " " + time + " · "
                + (place.trim().isEmpty() ? "장소 이름 미등록" : place));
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
        promiseLoadVersion++;
        if (layoutActivePromiseList != null) layoutActivePromiseList.removeCallbacks(refreshPromiseBadges);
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
