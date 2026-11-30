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

import androidx.appcompat.app.AlertDialog;
import androidx.appcompat.app.AppCompatActivity;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import java.util.List;
import java.util.Map;

public class ArrivalResultActivity extends AppCompatActivity {

    private DawagaFirebaseManager firebaseManager;
    private ArrivalRankAdapter adapter;

    private TextView tvResultSummary;
    private String roomCode;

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

        // Firebase 매니저 생성
        firebaseManager = new DawagaFirebaseManager();

        // 홈으로 돌아가기 버튼
        Button btnHome = findViewById(R.id.btn_result_home);

        btnHome.setOnClickListener(v -> goHome());

        // 약속 종료 확인 버튼
        Button btnEndMeeting = findViewById(R.id.btn_end_meeting);

        btnEndMeeting.setOnClickListener(v -> {

            AlertDialog dialog = new AlertDialog.Builder(this)
                    .setTitle("약속 종료")
                    .setMessage("약속을 종료하고 홈으로 돌아갈까요?")
                    .setNegativeButton("취소", null)
                    .setPositiveButton("확인", (d, which) -> goHome())
                    .create();

            dialog.setOnShowListener(d -> {

                // 취소 버튼 글자색
                dialog.getButton(AlertDialog.BUTTON_NEGATIVE)
                        .setTextColor(Color.parseColor("#555555"));

                // 확인 버튼 글자색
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
