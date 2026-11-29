package com.example.dawaga.location;

import android.content.Context;
import android.content.Intent;
import android.os.Bundle;

import androidx.activity.OnBackPressedCallback;
import androidx.annotation.NonNull;
import androidx.appcompat.app.AppCompatActivity;

import com.example.dawaga.ArrivalResultActivity;
import com.example.dawaga.MainActivity;
import com.example.dawaga.R;

/**
 * 종료된 약속 (피그마 · 17).
 *
 * 이미 종료된(CLOSED / EXPIRED) 약속방에 들어왔을 때 보여 준다.
 * "결과 확인하기"는 도착 결과(ArrivalResultActivity), "홈으로 이동"은 홈(MainActivity)으로 간다.
 *
 * 여는 쪽:
 * <pre>
 * PromiseEndedActivity.start(this, roomCode);
 * </pre>
 */
public class PromiseEndedActivity extends AppCompatActivity {

    /** ArrivalResultActivity가 읽는 키와 같은 이름 */
    public static final String EXTRA_ROOM_CODE = "ROOM_CODE";

    public static void start(@NonNull Context context, @NonNull String roomCode) {
        context.startActivity(new Intent(context, PromiseEndedActivity.class)
                .putExtra(EXTRA_ROOM_CODE, roomCode));
    }

    /** 방 상태가 종료(마감 완료 또는 시간 만료)인지 */
    public static boolean isEndedStatus(String status) {
        return "CLOSED".equals(status) || "EXPIRED".equals(status);
    }

    private String roomCode;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_promise_ended);

        roomCode = getIntent().getStringExtra(EXTRA_ROOM_CODE);

        findViewById(R.id.btn_back_ended).setOnClickListener(v -> goHome());
        findViewById(R.id.btn_go_home).setOnClickListener(v -> goHome());
        findViewById(R.id.btn_view_result).setOnClickListener(v -> openResult());

        // 종료된 약속 화면 아래에는 돌아갈 약속 화면이 없으므로 뒤로 가기도 홈으로 보낸다
        getOnBackPressedDispatcher().addCallback(this, new OnBackPressedCallback(true) {
            @Override
            public void handleOnBackPressed() {
                goHome();
            }
        });
    }

    private void openResult() {
        if (roomCode == null) {
            goHome();
            return;
        }
        startActivity(new Intent(this, ArrivalResultActivity.class)
                .putExtra(EXTRA_ROOM_CODE, roomCode));
        finish();
    }

    private void goHome() {
        // ArrivalStatusActivity의 기존 홈 이동과 같은 방식
        Intent intent = new Intent(this, MainActivity.class)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_NEW_TASK);
        startActivity(intent);
        finish();
    }
}
