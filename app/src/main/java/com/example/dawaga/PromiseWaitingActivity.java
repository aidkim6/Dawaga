package com.example.dawaga;

import android.content.ClipData;
import android.content.ClipboardManager;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.text.format.DateFormat;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.Button;
import android.widget.ImageButton;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.TextView;
import android.widget.Toast;

import androidx.appcompat.app.AppCompatActivity;
import androidx.appcompat.app.AlertDialog;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.google.firebase.firestore.DocumentSnapshot;
import com.example.dawaga.location.LocationReadiness;
import com.example.dawaga.location.LocationRules;
import com.example.dawaga.location.LocationShareWaitingActivity;
import com.example.dawaga.location.PromiseEndedActivity;
import com.example.dawaga.location.ShareCountdown;

import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;

public class PromiseWaitingActivity extends AppCompatActivity {

    private TextView tvParticipantCount;
    private LinearLayout layoutParticipantList;
    private Button btnConfirmInfo;
    private TextView tvShareStart;
    private TextView tvShareStatus;
    private TextView tvTitle;
    private TextView tvDatetimePlace;
    private final Handler shareStatusHandler = new Handler(Looper.getMainLooper());
    private final Runnable shareStatusUpdate = this::renderShareStatus;
    private boolean shareStatusVisible;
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
    private boolean removingRoom;

    private long meetTimeMillis = 0L;
    private double destLat = 37.5926;
    private double destLng = 127.0164;
    private boolean hasDestination;

    private DawagaFirebaseManager firebaseManager;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_promise_waiting);

        firebaseManager = new DawagaFirebaseManager();

        ImageButton btnBack = findViewById(R.id.btn_back_waiting);
        tvTitle = findViewById(R.id.tv_waiting_title);
        tvDatetimePlace = findViewById(R.id.tv_waiting_datetime_place);
        tvParticipantCount = findViewById(R.id.tv_participant_count);
        layoutParticipantList = findViewById(R.id.layout_participant_list);
        btnConfirmInfo = findViewById(R.id.btn_confirm_promise_info);
        TextView btnMore = findViewById(R.id.btn_waiting_more);

        tvShareStart = findViewById(R.id.tv_waiting_share_start);
        tvShareStatus = findViewById(R.id.tv_waiting_status_badge);

        title = getIntent().getStringExtra("promise_title");
        date = getIntent().getStringExtra("promise_date");
        time = getIntent().getStringExtra("promise_time");
        place = getIntent().getStringExtra("promise_place");
        roomCode = getIntent().getStringExtra("room_code");
        meetTimeMillis = getIntent().getLongExtra("meet_time", 0L);
        destLat = getIntent().getDoubleExtra("dest_lat", 37.5926);
        destLng = getIntent().getDoubleExtra("dest_lng", 127.0164);
        hasDestination = getIntent().hasExtra("dest_lat") && getIntent().hasExtra("dest_lng");

        if (title == null || title.isEmpty()) title = "새 약속";
        if (date == null) date = "";
        if (time == null) time = "";
        if (place == null || place.isEmpty()) place = "장소 미정";
        if (roomCode == null || roomCode.isEmpty()) roomCode = "ABC123";

        renderRoomSummary();

        ArrayList<String> incomingMembers = getIntent().getStringArrayListExtra("participants");
        if (incomingMembers != null && !incomingMembers.isEmpty()) {
            participants.addAll(incomingMembers);
        } else {
            participants.add("나");
        }
        renderParticipants();

        startListeningMembers();
        firebaseManager.listenRoomDetails(roomCode, this::applyRoomDetails, () -> {
            if (!removingRoom) returnHome("삭제된 약속이에요.");
        });

        btnBack.setOnClickListener(v -> finish());
        btnMore.setOnClickListener(this::showPromiseSettingsPopup);
        btnConfirmInfo.setOnClickListener(v -> openLocationShareWaiting());
    }

    @Override
    protected void onResume() {
        super.onResume();
        shareStatusVisible = true;
        renderShareStatus();
    }

    @Override
    protected void onPause() {
        shareStatusVisible = false;
        shareStatusHandler.removeCallbacks(shareStatusUpdate);
        super.onPause();
    }

    private void renderShareStatus() {
        shareStatusHandler.removeCallbacks(shareStatusUpdate);
        long now = System.currentTimeMillis();
        if (meetTimeMillis > 0) {
            Date start = new Date(ShareCountdown.shareStartMillis(meetTimeMillis));
            String day = DateFormat.format("M월 d일", start).toString();
            String time = DateFormat.getTimeFormat(this).format(start);
            tvShareStart.setText("위치 공유 시작 · " + day + " " + time);
        }

        boolean ended = PromiseEndedActivity.isEndedStatus(roomStatus) || "CLOSING".equals(roomStatus)
                || LocationRules.isShareEnded(now, meetTimeMillis);
        boolean started = meetTimeMillis > 0 && LocationRules.isShareWindow(now, meetTimeMillis);
        LocationReadiness.State readiness = LocationReadiness.check(this);
        String status;
        if (ended) {
            status = "내 위치 · 공유 종료";
        } else if (readiness == LocationReadiness.State.NO_PERMISSION) {
            status = "내 위치 · 권한 필요";
        } else if (readiness == LocationReadiness.State.LOCATION_OFF) {
            status = "내 위치 · 기기 위치 켜기 필요";
        } else if (started) {
            status = "내 위치 · 도착 현황에서 공유 가능";
        } else {
            status = "내 위치 · 공유 대기 중";
        }
        tvShareStatus.setText(status);
        btnConfirmInfo.setText(ended ? "종료된 약속 확인" : started ? "도착 현황 열기" : "위치 공유 타이머");
        if (!ended && shareStatusVisible) {
            long nextUpdate = meetTimeMillis <= 0 ? 30_000L
                    : (started ? LocationRules.shareEndMillis(meetTimeMillis)
                    : ShareCountdown.shareStartMillis(meetTimeMillis)) - now;
            shareStatusHandler.postDelayed(shareStatusUpdate, Math.max(1L, Math.min(30_000L, nextUpdate)));
        }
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
        Button btnEditPromise = popupView.findViewById(R.id.btn_edit_promise);
        Button btnRemovePromise = popupView.findViewById(R.id.btn_remove_promise);
        String userId = getSharedPreferences("DawagaPrefs", MODE_PRIVATE).getString("userId", null);
        boolean isHost = hostId != null && hostId.equals(userId);
        boolean canRemove = userId != null && hostId != null && "ACTIVE".equals(roomStatus);
        btnRemovePromise.setVisibility(canRemove ? View.VISIBLE : View.GONE);
        btnRemovePromise.setEnabled(!removingRoom);
        btnRemovePromise.setText(isHost ? "약속 삭제하기" : "약속방 나가기");
        btnRemovePromise.setOnClickListener(v -> {
            popupWindow.dismiss();
            confirmRoomRemoval(userId, isHost);
        });
        btnEditPromise.setOnClickListener(v -> {
            popupWindow.dismiss();
            openPromiseEditor();
        });

        tvShowPromiseInfo.setOnClickListener(v -> {
            popupWindow.dismiss();
            showPromiseDetailDialog();
        });

        btnCopyPromiseCode.setOnClickListener(v -> {
            popupWindow.dismiss();
            copyInviteCode();
        });

        popupWindow.showAsDropDown(anchor, -(popupWidth - anchor.getWidth()), 0);
    }

    private void confirmRoomRemoval(String userId, boolean deleteRoom) {
        if (deleteRoom) {
            View content = getLayoutInflater().inflate(R.layout.dialog_delete_promise, null);
            TextView promiseName = content.findViewById(R.id.tv_delete_promise_name);
            promiseName.setText(title);
            AlertDialog dialog = dialogBuilder().setView(content).show();
            content.findViewById(R.id.btn_cancel_delete_promise).setOnClickListener(v -> dialog.dismiss());
            content.findViewById(R.id.btn_confirm_delete_promise).setOnClickListener(v -> {
                dialog.dismiss();
                removeRoom(userId, true);
            });
            return;
        }

        dialogBuilder()
                .setTitle("약속방에서 나갈까요?")
                .setMessage("참가자 목록과 내 약속 목록에서 빠지고 위치 공유가 중단돼요.")
                .setNegativeButton("취소", null)
                .setPositiveButton("나가기", (dialog, which) -> removeRoom(userId, false))
                .show();
    }

    private void removeRoom(String userId, boolean deleteRoom) {
        removingRoom = true;
        btnConfirmInfo.setEnabled(false);
        (deleteRoom ? firebaseManager.deleteRoom(roomCode, userId)
                : firebaseManager.leaveRoom(roomCode, userId))
                .addOnSuccessListener(ignored -> returnHome(deleteRoom
                        ? "약속을 삭제했어요." : "약속방에서 나왔어요."))
                .addOnFailureListener(error -> {
                    removingRoom = false;
                    btnConfirmInfo.setEnabled(true);
                    android.util.Log.e("PromiseWaiting", "약속방 처리 실패", error);
                    if (!isFinishing() && !isDestroyed()) {
                        Toast.makeText(this, "처리하지 못했어요. 다시 시도해 주세요.",
                                Toast.LENGTH_SHORT).show();
                    }
                });
    }

    private void returnHome(String message) {
        MainActivity.removeSavedPromise(this, roomCode);
        if (isFinishing() || isDestroyed()) return;
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
        startActivity(new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP));
        finish();
    }

    private void openPromiseEditor() {
        String userId = getSharedPreferences("DawagaPrefs", MODE_PRIVATE).getString("userId", null);
        if (hostId == null) {
            showEditNotice("방장 정보를 아직 확인할 수 없어요. 잠시 후 다시 시도해 주세요.");
        } else if (!hostId.equals(userId)) {
            showEditNotice("방장만 약속을 수정할 수 있어요.");
        } else if (!DawagaFirebaseManager.canEditRoom(userId, hostId, roomStatus,
                meetTimeMillis, System.currentTimeMillis())) {
            showEditNotice("위치 공유가 시작되기 전까지 약속을 수정할 수 있어요.");
        } else {
            Intent edit = new Intent(this, CreatePromiseActivity.class)
                    .putExtra(CreatePromiseActivity.EXTRA_EDIT_ROOM, roomCode)
                    .putExtra("promise_title", title)
                    .putExtra("promise_place", place)
                    .putExtra("meet_time", meetTimeMillis);
            if (hasDestination) edit.putExtra("dest_lat", destLat).putExtra("dest_lng", destLng);
            startActivity(edit);
        }
    }

    private void showEditNotice(String message) {
        View content = getLayoutInflater().inflate(R.layout.dialog_promise_edit_notice, null);
        TextView explanation = content.findViewById(R.id.tv_promise_edit_notice);
        explanation.setText(message);
        AlertDialog dialog = dialogBuilder()
                .setView(content)
                .setPositiveButton("확인", null)
                .show();
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(SetupScreen.BLUE);
    }

    private void applyRoomDetails(DocumentSnapshot room) {
        hostId = room.getString("hostId");
        roomStatus = room.getString("status");
        String name = room.getString("roomName");
        if (name != null && !name.trim().isEmpty()) title = name;
        Long meeting = room.getLong("meetTime");
        if (meeting != null && meeting > 0) {
            meetTimeMillis = meeting;
            Date value = new Date(meeting);
            date = DateFormat.format("M월 d일 (EEE)", value).toString();
            time = DateFormat.getTimeFormat(this).format(value);
        }
        Double latitude = room.getDouble("destLatitude");
        Double longitude = room.getDouble("destLongitude");
        if (latitude != null && longitude != null) {
            destLat = latitude;
            destLng = longitude;
            hasDestination = true;
        }
        String location = room.getString("place");
        if (location != null && !location.trim().isEmpty()) place = location;
        renderRoomSummary();
        renderParticipants();
        renderShareStatus();
    }

    private void renderRoomSummary() {
        tvTitle.setText(title);
        String meta = (date + " " + time).trim();
        tvDatetimePlace.setText(meta.isEmpty() ? place : meta + " · " + place);
    }


    private void openLocationShareWaiting() {
        if (PromiseEndedActivity.isEndedStatus(roomStatus) || "CLOSING".equals(roomStatus)
                || LocationRules.isShareEnded(System.currentTimeMillis(), meetTimeMillis)) {
            PromiseEndedActivity.start(this, roomCode);
            return;
        }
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
                            : 0L;
                    if (mTime <= 0) {
                        Toast.makeText(PromiseWaitingActivity.this,
                                "약속 시간을 확인할 수 없어요.", Toast.LENGTH_SHORT).show();
                        return;
                    }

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

    private void copyInviteCode() {
        ClipboardManager clipboard = (ClipboardManager) getSystemService(Context.CLIPBOARD_SERVICE);
        if (clipboard != null) {
            clipboard.setPrimaryClip(ClipData.newPlainText("초대 코드", roomCode));
            if (android.os.Build.VERSION.SDK_INT < 33) {
                Toast.makeText(this, "초대 코드를 복사했어요.", Toast.LENGTH_SHORT).show();
            }
        }
    }

    private MaterialAlertDialogBuilder dialogBuilder() {
        return new MaterialAlertDialogBuilder(this).setBackground(getDrawable(R.drawable.bg_promise_dialog));
    }

    private void showPromiseDetailDialog() {
        View details = getLayoutInflater().inflate(R.layout.dialog_promise_details, null);
        TextView name = details.findViewById(R.id.tv_detail_name);
        TextView schedule = details.findViewById(R.id.tv_detail_schedule);
        TextView location = details.findViewById(R.id.tv_detail_location);
        TextView code = details.findViewById(R.id.tv_detail_code);
        TextView share = details.findViewById(R.id.tv_detail_share);
        name.setText(title);
        String datetime = (date + " " + time).trim();
        schedule.setText(datetime.isEmpty() ? "일시 미정" : datetime);
        location.setText(place);
        code.setText(roomCode);
        share.setText(tvShareStart.getText());

        androidx.appcompat.app.AlertDialog dialog = dialogBuilder()
                .setView(details)
                .setNeutralButton("코드 복사", null)
                .setPositiveButton("닫기", null)
                .show();
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL).setTextColor(SetupScreen.INK);
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_NEUTRAL)
                .setOnClickListener(v -> copyInviteCode());
        dialog.getButton(androidx.appcompat.app.AlertDialog.BUTTON_POSITIVE).setTextColor(SetupScreen.BLUE);
    }
}
