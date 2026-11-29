package com.example.dawaga.location;

import android.os.Bundle;

import androidx.appcompat.app.AppCompatActivity;

import com.example.dawaga.R;

/**
 * 약속 종료 확인 (피그마 · 14). 방장만 연다.
 *
 * 화면만 담당한다. "약속 종료하기"를 누르면 RESULT_OK, "계속 진행하기"나 뒤로 가기면
 * RESULT_CANCELED로 닫힌다. 실제 마감(DawagaFirebaseManager.closeRoom)은 여는 쪽
 * (ArrivalStatusActivity)이 결과를 받아서 처리한다.
 */
public class PromiseEndConfirmActivity extends AppCompatActivity {

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_promise_end_confirm);

        findViewById(R.id.btn_back_end_confirm).setOnClickListener(v -> cancel());
        findViewById(R.id.btn_continue_promise).setOnClickListener(v -> cancel());
        findViewById(R.id.btn_end_promise).setOnClickListener(v -> {
            setResult(RESULT_OK);
            finish();
        });
    }

    private void cancel() {
        setResult(RESULT_CANCELED);
        finish();
    }
}
