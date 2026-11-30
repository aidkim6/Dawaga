package com.example.dawaga;

import static android.content.Intent.getIntent;

import android.content.Intent;
import android.os.Bundle;
import android.widget.Button;
import android.widget.TextView;
import android.widget.Toast;

import android.graphics.Color;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.widget.LinearLayout;
import android.view.View;
import android.location.Address;
import android.location.Geocoder;
import java.io.IOException;
import java.util.Locale;

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Map;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;
import java.util.ArrayList;

public class ArrivalResultActivity extends AppCompatActivity {

    private DawagaFirebaseManager firebaseManager;
    private ArrivalRankAdapter adapter;

    private TextView tvResultSummary;
    private String roomCode;
    private TextView tvMeetTime;
    private TextView tvClosedTime;
    private TextView tvCloseReason;
    private TextView tvResultPromiseName;
    private TextView tvResultPromisePlace;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_arrival_result);

        // 이전 화면으로 돌아가기
        TextView btnBack = findViewById(R.id.btn_back_arrival_result);

        btnBack.setOnClickListener(v -> finish());

        // 이전 화면에서 전달받은 방 코드
        roomCode = getIntent().getStringExtra("ROOM_CODE");

        if (roomCode == null || roomCode.isEmpty()) {
            Toast.makeText(
                    this,
                    "약속 정보를 찾을 수 없습니다.",
                    Toast.LENGTH_SHORT
            ).show();

            finish();
            return;
        }

        // 순위 목록 연결
        RecyclerView recyclerView =
                findViewById(R.id.rv_final_ranking);

        recyclerView.setLayoutManager(
                new LinearLayoutManager(this)
        );

        adapter = new ArrivalRankAdapter();
        recyclerView.setAdapter(adapter);

        tvResultSummary = findViewById(R.id.tv_result_summary);
        tvResultPromiseName = findViewById(R.id.tv_result_promise_name);
        tvResultPromisePlace = findViewById(R.id.tv_result_promise_place);

        // Firebase 매니저 생성
        firebaseManager = new DawagaFirebaseManager();
        // 약속 종료 정보 TextView 연결
        tvMeetTime = findViewById(R.id.tv_meet_time);
        tvClosedTime = findViewById(R.id.tv_closed_time);
        tvCloseReason = findViewById(R.id.tv_close_reason);

        // 홈으로 돌아가기 버튼
        Button btnHome = findViewById(R.id.btn_result_home);

        btnHome.setOnClickListener(v -> goHome());

        // 약속 종료 확인 버튼
        Button btnEndMeeting = findViewById(R.id.btn_end_meeting);

// 약속 상태 실시간 확인
        firebaseManager.listenRoomDetails(roomCode, room -> {
            runOnUiThread(() -> {

                // 약속 상태 확인
                String status = room.getString("status");

                boolean isActive = "ACTIVE".equals(status);

                btnEndMeeting.setVisibility(
                        isActive ? View.VISIBLE : View.GONE
                );

                // 약속 이름 표시
                String promiseName = room.getString("roomName");

                if (promiseName != null && !promiseName.trim().isEmpty()) {
                    tvResultPromiseName.setText(promiseName);
                } else {
                    tvResultPromiseName.setText("약속 이름 정보 없음");
                }

                // 약속 장소 표시
                // 약속 장소 표시 (위도, 경도를 주소로 변환)
                Object latValue = room.get("destLatitude");
                Object lngValue = room.get("destLongitude");

                if (latValue instanceof Number && lngValue instanceof Number) {

                    double latitude = ((Number) latValue).doubleValue();
                    double longitude = ((Number) lngValue).doubleValue();

                    new Thread(() -> {
                        try {
                            Geocoder geocoder = new Geocoder(
                                    ArrivalResultActivity.this,
                                    Locale.KOREA
                            );

                            List<Address> addresses =
                                    geocoder.getFromLocation(latitude, longitude, 1);

                            String place = "약속 장소를 확인할 수 없습니다.";

                            if (addresses != null && !addresses.isEmpty()) {
                                String address = addresses.get(0).getAddressLine(0);

                                if (address != null) {
                                    place = address;
                                }
                            }

                            String finalPlace = place;

                            runOnUiThread(() ->
                                    tvResultPromisePlace.setText(finalPlace)
                            );

                        } catch (IOException e) {
                            runOnUiThread(() ->
                                    tvResultPromisePlace.setText(
                                            "약속 장소를 불러오지 못했습니다."
                                    )
                            );
                        }
                    }).start();

                } else {
                    tvResultPromisePlace.setText("약속 장소 정보 없음");
                }

                // 약속 종료 정보 표시
                displayPromiseEndInfo(room);
            });
        });

        btnEndMeeting.setOnClickListener(v -> {
            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("약속 종료")
                    .setMessage("약속을 종료하고 홈으로 돌아갈까요?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("확인", (d, which) -> goHome())
                    .create();

            dialog.setOnShowListener(d -> {
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                        .setTextColor(Color.parseColor("#555555"));

                dialog.getButton(AlertDialog.BUTTON_POSITIVE)
                        .setTextColor(getColor(R.color.promise_picker_accent));
            });

            dialog.show();
        });

        // Firestore에서 실시간 도착 정보 받기
        listenArrivalResults();
    }


    private void listenArrivalResults() {

        // Firebase에 저장된 최종 결과 가져오기
        firebaseManager.listenFinalResults(
                roomCode,
                results -> {

                    runOnUiThread(() -> {

                        // Adapter에 최종 결과 전달
                        adapter.updateMembers(results);

                        int totalCount = results.size();
                        int onTimeCount = 0;
                        int lateCount = 0;
                        int noShowCount = 0;

                        // 결과별 인원 계산
                        for (Map<String, Object> member : results) {

                            String resultStatus =
                                    String.valueOf(
                                            member.get("resultStatus")
                                    );

                            switch (resultStatus) {

                                case "ON_TIME":
                                    onTimeCount++;
                                    break;

                                case "LATE":
                                    lateCount++;
                                    break;

                                case "NO_SHOW":
                                    noShowCount++;
                                    break;
                            }
                        }

                        // 결과 요약 표시
                        tvResultSummary.setText(
                                "참여자 " + totalCount + "명"
                                        + " · 정시 도착 " + onTimeCount + "명"
                                        + " · 지각 " + lateCount + "명"
                                        + " · 미도착 " + noShowCount + "명"
                        );
                    });
                }
        );
    }

    // 약속 종료 정보 불러오기
    private void displayPromiseEndInfo(
            com.google.firebase.firestore.DocumentSnapshot room) {

        if (room == null || !room.exists()) return;

        Long meetTime = room.getLong("meetTime");
        Long closedAt = room.getLong("closedAt");
        String closeReason = room.getString("closeReason");

        SimpleDateFormat sdf = new SimpleDateFormat(
                "yyyy년 M월 d일 a h:mm",
                Locale.KOREA
        );

        if (meetTime != null) {
            tvMeetTime.setText(
                    "약속 예정 시간 : " +
                            sdf.format(new Date(meetTime))
            );
        }

        if (closedAt != null) {
            tvClosedTime.setText(
                    "약속 종료 시간 : " +
                            sdf.format(new Date(closedAt))
            );
        }

        String reasonText = "종료 사유를 확인할 수 없습니다.";

        if ("TIME_LIMIT".equals(closeReason)) {

            reasonText = "약속 시간 30분 경과로 자동 종료";

        } else if ("HOST_MANUAL".equals(closeReason)) {

            reasonText = "방장이 직접 약속 종료";

        } else if ("ALL_ARRIVED".equals(closeReason)) {

            boolean hasLateMember = false;

            Object data = room.get("finalResults");

            if (data instanceof List<?>) {
                for (Object item : (List<?>) data) {

                    if (item instanceof Map<?, ?>) {

                        Map<?, ?> member = (Map<?, ?>) item;

                        if ("LATE".equals(
                                String.valueOf(member.get("resultStatus")))) {

                            hasLateMember = true;
                            break;
                        }
                    }
                }
            }

            reasonText = hasLateMember
                    ? "지각자가 있었지만 제한 시간 내 전원 도착하여 자동 종료"
                    : "모든 참여자가 제시간에 도착하여 자동 종료";
        }

        tvCloseReason.setText("종료 사유 : " + reasonText);
    }
    // 메인 화면으로 이동
    private void goHome() {

        Intent intent = new Intent(
                ArrivalResultActivity.this,
                MainActivity.class
        );

        intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP
                        | Intent.FLAG_ACTIVITY_SINGLE_TOP
        );

        startActivity(intent);
        finish();
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();

        if (firebaseManager != null) {
            firebaseManager.stopListening();
        }
    }
}
