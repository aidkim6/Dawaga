package com.example.dawaga;

import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

public class ArrivalRankAdapter
        extends RecyclerView.Adapter<ArrivalRankAdapter.RankViewHolder> {

    private final List<Map<String, Object>> members = new ArrayList<>();

    // Firebase 최종 결과 목록을 받아 정렬
    public void updateMembers(List<Map<String, Object>> newMembers) {

        members.clear();

        if (newMembers != null) {
            members.addAll(newMembers);
        }

        // 도착자 먼저, 미도착자는 마지막
        Collections.sort(members, (a, b) -> {

            String statusA = getResultStatus(a);
            String statusB = getResultStatus(b);

            int orderA = getStatusOrder(statusA);
            int orderB = getStatusOrder(statusB);

            if (orderA != orderB) {
                return Integer.compare(orderA, orderB);
            }

            // 같은 도착 상태끼리는 도착 시간순
            return Long.compare(
                    getArrivedAt(a),
                    getArrivedAt(b)
            );
        });

        notifyDataSetChanged();
    }

    // 결과 상태 가져오기
    private String getResultStatus(Map<String, Object> member) {

        Object value = member.get("resultStatus");

        return value == null ? "NO_SHOW" : value.toString();
    }

    // 정렬 순서: 정시 도착 → 지각 → 미도착
    private int getStatusOrder(String status) {

        switch (status) {
            case "ON_TIME":
                return 0;

            case "LATE":
                return 1;

            case "NO_SHOW":
            default:
                return 2;
        }
    }

    // 도착 시간 가져오기
    private long getArrivedAt(Map<String, Object> member) {

        Object value = member.get("arrivedAt");

        if (value instanceof Number) {
            return ((Number) value).longValue();
        }

        return Long.MAX_VALUE;
    }

    @NonNull
    @Override
    public RankViewHolder onCreateViewHolder(
            @NonNull ViewGroup parent,
            int viewType) {

        View view = LayoutInflater.from(parent.getContext())
                .inflate(R.layout.item_arrival_rank, parent, false);

        return new RankViewHolder(view);
    }

    @Override
    public void onBindViewHolder(
            @NonNull RankViewHolder holder,
            int position) {

        Map<String, Object> member = members.get(position);

        // 닉네임 표시
        Object nicknameValue = member.get("nickname");

        String nickname = nicknameValue == null
                ? "이름 없음"
                : nicknameValue.toString();

        holder.tvName.setText(nickname);

        // 결과 상태 표시
        String resultStatus = getResultStatus(member);

        switch (resultStatus) {

            case "ON_TIME":
                holder.tvStatus.setText("정시 도착");
                holder.tvStatus.setTextColor(
                        android.graphics.Color.parseColor("#25845A")
                );
                break;

            case "LATE":
                holder.tvStatus.setText("지각");
                holder.tvStatus.setTextColor(
                        android.graphics.Color.parseColor("#E58A24")
                );
                break;

            case "NO_SHOW":
            default:
                holder.tvStatus.setText("미도착");
                holder.tvStatus.setTextColor(
                        android.graphics.Color.parseColor("#D9534F")
                );
                break;
        }

        // 도착 순위와 시간 표시
        long arrivedAt = getArrivedAt(member);

        if ("NO_SHOW".equals(resultStatus)
                || arrivedAt == Long.MAX_VALUE) {

            holder.tvRank.setText("-");
            holder.tvTime.setText("--:--");

        } else {

            // 미도착자는 순위에 포함하지 않음
            int rank = 1;

            for (int i = 0; i < position; i++) {

                if (!"NO_SHOW".equals(
                        getResultStatus(members.get(i)))) {
                    rank++;
                }
            }

            holder.tvRank.setText(String.valueOf(rank));

            SimpleDateFormat format =
                    new SimpleDateFormat("HH:mm", Locale.KOREA);

            holder.tvTime.setText(
                    format.format(new Date(arrivedAt))
            );
        }
    }

    @Override
    public int getItemCount() {
        return members.size();
    }

    static class RankViewHolder extends RecyclerView.ViewHolder {

        TextView tvRank;
        TextView tvName;
        TextView tvStatus;
        TextView tvTime;

        RankViewHolder(@NonNull View itemView) {
            super(itemView);

            tvRank = itemView.findViewById(R.id.tv_rank);
            tvName = itemView.findViewById(R.id.tv_rank_name);
            tvStatus = itemView.findViewById(R.id.tv_result_status);
            tvTime = itemView.findViewById(R.id.tv_arrival_time);
        }
    }
}
