package com.example.dawaga;

import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;

import com.example.dawaga.location.LocationShareWaitingActivity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public class PromiseWaitingActivity extends AppCompatActivity {

    private TextView tvParticipantCount;
    private LinearLayout layoutParticipantList;
    private Button btnConfirmInfo;
    private final List<String> participants = new ArrayList<>();

    // 참여자별 Firebase 사용자 ID
    private final List<String> participantUserIds = new ArrayList<>();

    // 약속방 방장 ID
    private String hostId;

    private String title;
    private String date;
    private String time;
    private String place;
    private String roomCode;
    private String roomStatus = "ACTIVE";

    private long meetTimeMillis = 0L;
    private double destLat = 37.5926;
    private double destLng = 127.0164;

    private DawagaFirebaseManager firebaseManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_promise_waiting);

        firebaseManager = new DawagaFirebaseManager();

        ImageButton btnBack = findViewById(R.id.btn_back_waiting);
        TextView tvTitle = findViewById(R.id.tv_waiting_title);
        TextView tvDatetimePlace = findViewById(R.id.tv_waiting_datetime_place);
        tvParticipantCount = findViewById(R.id.tv_participant_count);
        layoutParticipantList = findViewById(R.id.layout_participant_list);
        btnConfirmInfo = findViewById(R.id.btn_confirm_promise_info);
        TextView btnMore = findViewById(R.id.btn_waiting_more);

        btnConfirmInfo.setText("약속 위치공유 타이머");

        title = getIntent().getStringExtra("promise_title");
        date = getIntent().getStringExtra("promise_date");
        time = getIntent().getStringExtra("promise_time");
        place = getIntent().getStringExtra("promise_place");
        roomCode = getIntent().getStringExtra("room_code");
        meetTimeMillis = getIntent().getLongExtra("meet_time", 0L);
        destLat = getIntent().getDoubleExtra("dest_lat", 37.5926);
        destLng = getIntent().getDoubleExtra("dest_lng", 127.0164);

        if (title == null || title.isEmpty()) title = "새 약속";
        if (date == null) date = "";
        if (time == null) time = "";
        if (place == null || place.isEmpty()) place = "장소 미정";
        if (roomCode == null || roomCode.isEmpty()) roomCode = "ABC123";

        tvTitle.setText(title);
        String meta = (date + " " + time).trim();
        tvDatetimePlace.setText(meta.isEmpty() ? place : meta + " · " + place);

        ArrayList<String> incomingMembers = getIntent().getStringArrayListExtra("participants");
        if (incomingMembers != null && !incomingMembers.isEmpty()) {
            participants.addAll(incomingMembers);
        } else {
            participants.add("나");
        }
        renderParticipants();

        loadRoomMeta();
        startListeningMembers();

        btnBack.setOnClickListener(v -> finish());
        btnMore.setOnClickListener(this::showPromiseSettingsPopup);
        btnConfirmInfo.setOnClickListener(v -> openLocationShareWaiting());
    }

    private void showPromiseSettingsPopup(View anchor) {
        View popupView = LayoutInflater.from(this).inflate(R.layout.popup_promise_settings, null);
        float density = getResources().getDisplayMetrics().density;
        int popupWidth = (int) (180 * density);

        PopupWindow popupWindow = new PopupWindow(
                popupView,
                popupWidth,
                LinearLayout.LayoutParams.WRAP_CONTENT,
                true
        );
        popupWindow.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
        popupWindow.setElevation(8 * density);

        Button tvShowPromiseInfo = popupView.findViewById(R.id.tv_show_promise_info);
        Button btnCopyPromiseCode = popupView.findViewById(R.id.btn_copy_promise_code);

        tvShowPromiseInfo.setOnClickListener(v -> {
            popupWindow.dismiss();
            showPromiseDetailDialog();
        });

        btnCopyPromiseCode.setOnClickListener(v -> {
            popupWindow.dismiss();
            ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
            if (clipboard != null) {
                clipboard.setPrimaryClip(ClipData.newPlainText("invite_code", roomCode));
                Toast.makeText(this, "초대 코드(" + roomCode + ")가 복사되었어요.", Toast.LENGTH_SHORT).show();
            }
        });

        popupWindow.showAsDropDown(anchor, -(popupWidth - anchor.getWidth()), 0);
    }

    private void loadRoomMeta() {
        if (roomCode == null || roomCode.isEmpty()) return;
        firebaseManager.joinRoom(roomCode, new DawagaFirebaseManager.OnRoomCallback() {
            @Override
            public void onSuccess(Map<String, Object> roomData) {
                if (roomData == null) return;
                // 방장 ID 저장
                Object hostObj = roomData.get("hostId");
                if (hostObj != null) {
                    hostId = String.valueOf(hostObj);
                }
                Object statusObj = roomData.get("status");

                if (statusObj != null) {
                    roomStatus = String.valueOf(statusObj);
                }

                // 방장 정보를 가져온 뒤 참여자 목록 갱신
                runOnUiThread(PromiseWaitingActivity.this::renderParticipants);
                if (roomData.get("meetTime") instanceof Number) {
                    meetTimeMillis = ((Number) roomData.get("meetTime")).longValue();
                }
                if (roomData.get("destLatitude") instanceof Number) {
                    destLat = ((Number) roomData.get("destLatitude")).doubleValue();
                }
                if (roomData.get("destLongitude") instanceof Number) {
                    destLng = ((Number) roomData.get("destLongitude")).doubleValue();
                }
                if (roomData.get("place") != null) {
                    String p = String.valueOf(roomData.get("place")).trim();
                    if (!p.isEmpty()) place = p;
                }
            }

            @Override
            public void onFailure(Exception e) {
            }
        });
    }


    private void openLocationShareWaiting() {
        if (meetTimeMillis > 0L) {
            LocationShareWaitingActivity.start(
                    this, roomCode, meetTimeMillis, destLat, destLng, place
            );
            return;
        }

        btnConfirmInfo.setEnabled(false);

        firebaseManager.joinRoom(roomCode, new DawagaFirebaseManager.OnRoomCallback() {
            @Override
            public void onSuccess(Map<String, Object> roomData) {
                runOnUiThread(() -> {
                    btnConfirmInfo.setEnabled(true);

                    long mTime = (roomData != null && roomData.get("meetTime") instanceof Number)
                            ? ((Number) roomData.get("meetTime")).longValue()
                            : System.currentTimeMillis() + (15 * 60 * 1000L);

                    double lat = (roomData != null && roomData.get("destLatitude") instanceof Number)
                            ? ((Number) roomData.get("destLatitude")).doubleValue()
                            : destLat;

                    double lng = (roomData != null && roomData.get("destLongitude") instanceof Number)
                            ? ((Number) roomData.get("destLongitude")).doubleValue()
                            : destLng;

                    String pName = (roomData != null && roomData.get("place") != null)
                            ? String.valueOf(roomData.get("place")).trim()
                            : place;

                    if (pName.isEmpty()) pName = place;

                    LocationShareWaitingActivity.start(
                            PromiseWaitingActivity.this,
                            roomCode,
                            mTime,
                            lat,
                            lng,
                            pName
                    );
                });
            }

            @Override
            public void onFailure(Exception e) {
                android.util.Log.e("PromiseWaiting", "약속 정보 조회 실패", e);

                runOnUiThread(() -> {
                    btnConfirmInfo.setEnabled(true);

                    Toast.makeText(
                            PromiseWaitingActivity.this,
                            "약속 정보를 불러오지 못했어요. 다시 시도해주세요.",
                            Toast.LENGTH_SHORT
                    ).show();
                });
            }
        });
    }


    private void startListeningMembers() {
        if (roomCode == null || roomCode.isEmpty()) return;

        firebaseManager.listenRoomMembers(roomCode, memberList -> {
            if (memberList == null) return;

            participants.clear();
            participantUserIds.clear();

            for (Object item : memberList) {
                if (item instanceof Map) {
                    Map<?, ?> member = (Map<?, ?>) item;

                    Object nickObj = member.get("nickname");
                    Object userIdObj = member.get("userId");

                    if (nickObj != null) {
                        participants.add(String.valueOf(nickObj));

                        participantUserIds.add(
                                userIdObj != null
                                        ? String.valueOf(userIdObj)
                                        : ""
                        );
                    }
                }
            }

            runOnUiThread(this::renderParticipants);
        });
    }


    @Override
    protected void onDestroy() {
        super.onDestroy();
        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }
    }

    private void renderParticipants() {
        tvParticipantCount.setText("참여자 " + participants.size() + "명");
        layoutParticipantList.removeAllViews();

        float density = getResources().getDisplayMetrics().density;

        int padH = (int) (20 * density);
        int padV = (int) (16 * density);
        int marginBottom = (int) (10 * density);

        for (int i = 0; i < participants.size(); i++) {

            String name = participants.get(i);

            String userId = i < participantUserIds.size()
                    ? participantUserIds.get(i)
                    : "";

            // 방장인지 확인
            boolean isHost = hostId != null
                    && !hostId.isEmpty()
                    && hostId.equals(userId);

            // 참여자 한 명의 가로 배치
            LinearLayout itemLayout = new LinearLayout(this);
            itemLayout.setOrientation(LinearLayout.HORIZONTAL);
            itemLayout.setGravity(android.view.Gravity.CENTER_VERTICAL);
            itemLayout.setBackgroundResource(R.drawable.bg_home_card);
            itemLayout.setPadding(padH, padV, padH, padV);

            // 닉네임
            TextView nameView = new TextView(this);
            nameView.setText(name);
            nameView.setTextSize(15f);
            nameView.setTextColor(Color.parseColor("#0F172A"));

            if (name.contains("나")) {
                nameView.setTypeface(null, Typeface.BOLD);
            }

            itemLayout.addView(nameView);

            // 방장인 경우에만 배지 표시
            if (isHost) {
                TextView badgeView = new TextView(this);

                badgeView.setText("방장");
                badgeView.setTextSize(10f);
                badgeView.setTextColor(Color.parseColor("#3979D6"));
                badgeView.setTypeface(null, Typeface.BOLD);
                badgeView.setBackgroundResource(R.drawable.bg_host_badge);

                int badgePadH = (int) (7 * density);
                int badgePadV = (int) (3 * density);

                badgeView.setPadding(
                        badgePadH,
                        badgePadV,
                        badgePadH,
                        badgePadV
                );

                LinearLayout.LayoutParams badgeParams =
                        new LinearLayout.LayoutParams(
                                LinearLayout.LayoutParams.WRAP_CONTENT,
                                LinearLayout.LayoutParams.WRAP_CONTENT
                        );

                badgeParams.leftMargin = (int) (6 * density);

                itemLayout.addView(badgeView, badgeParams);
            }

            LinearLayout.LayoutParams params =
                    new LinearLayout.LayoutParams(
                            LinearLayout.LayoutParams.MATCH_PARENT,
                            LinearLayout.LayoutParams.WRAP_CONTENT
                    );

            params.bottomMargin = marginBottom;

            layoutParticipantList.addView(itemLayout, params);
        }
    }

    private void showPromiseDetailDialog() {
        String infoMessage =
                "• 약속 이름: " + title + "\n" +
                        "• 일시: " + (date + " " + time).trim() + "\n" +
                        "• 장소: " + place + "\n" +
                        "• 초대 코드: " + roomCode + "\n\n" +
                        "약속 시간 10분 전부터 실시간 위치 공유가 시작됩니다.";

        new AlertDialog.Builder(this)
                .setTitle("약속 확인")
                .setMessage(infoMessage)
                .setPositiveButton("확인", null)
                .show();
    }
}