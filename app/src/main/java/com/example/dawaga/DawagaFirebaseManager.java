
package com.example.dawaga;

import android.content.Context;
import android.content.SharedPreferences;
import android.util.Log;

import com.google.android.gms.tasks.Task;
import com.example.dawaga.location.LocationRules;
import com.google.firebase.firestore.DocumentReference;
import com.google.firebase.firestore.DocumentSnapshot;
import com.google.firebase.firestore.FieldValue;
import com.google.firebase.firestore.FirebaseFirestore;
import com.google.firebase.firestore.FirebaseFirestoreException;
import com.google.firebase.firestore.ListenerRegistration;
import com.google.firebase.firestore.MetadataChanges;
import com.google.firebase.firestore.SetOptions;
import com.google.firebase.firestore.Source;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;

public class DawagaFirebaseManager {

    private static final String TAG = "DawagaFirebase";

    private final FirebaseFirestore db =
            FirebaseFirestore.getInstance();

    private ListenerRegistration membersListener;
    private ListenerRegistration roomListener;
    private ListenerRegistration resultsListener;

    // ==============================
    // 사용자 등록
    // ==============================

    public interface OnUserRegisteredListener {
        void onSuccess(String userId, String nickname);
        void onFailure(Exception e);
    }

    public void registerUser(
            Context context,
            String nickname,
            OnUserRegisteredListener listener
    ) {
        String userId = "user_" +
                UUID.randomUUID().toString().substring(0, 8);

        Map<String, Object> userData = new HashMap<>();
        userData.put("userId", userId);
        userData.put("nickname", nickname);

        db.collection("users")
                .document(userId)
                .set(userData)
                .addOnSuccessListener(aVoid -> {

                    SharedPreferences prefs =
                            context.getSharedPreferences(
                                    "DawagaPrefs",
                                    Context.MODE_PRIVATE
                            );

                    prefs.edit()
                            .putString("userId", userId)
                            .putString("nickname", nickname)
                            .apply();

                    listener.onSuccess(userId, nickname);
                })
                .addOnFailureListener(listener::onFailure);
    }

    // ==============================
    // 약속방 생성
    // ==============================

    public interface OnRoomCallback {
        void onSuccess(Map<String, Object> roomData);
        void onFailure(Exception e);
    }

    public void createRoom(
            String roomName,
            double destLat,
            double destLng,
            long meetTimeMillis,
            String hostId,
            OnRoomCallback callback
    ) {
        createRoom(roomName, "", destLat, destLng, meetTimeMillis, hostId, callback);
    }

    public void createRoom(
            String roomName,
            String place,
            double destLat,
            double destLng,
            long meetTimeMillis,
            String hostId,
            OnRoomCallback callback
    ) {
        if (hostId == null || hostId.trim().isEmpty()) {
            callback.onFailure(
                    new Exception("방장 사용자 정보가 없습니다.")
            );
            return;
        }

        createUniqueRoom(
                roomName,
                place,
                destLat,
                destLng,
                meetTimeMillis,
                hostId,
                0,
                callback
        );
    }


    private void createUniqueRoom(
            String roomName,
            String place,
            double destLat,
            double destLng,
            long meetTimeMillis,
            String hostId,
            int retryCount,
            OnRoomCallback callback
    ) {
        if (retryCount >= 5) {
            callback.onFailure(
                    new Exception("방 코드 생성에 실패했습니다.")
            );
            return;
        }

        String roomCode = UUID.randomUUID()
                .toString()
                .substring(0, 6)
                .toUpperCase();

        db.collection("rooms")
                .document(roomCode)
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (snapshot.exists()) {
                        createUniqueRoom(
                                roomName,
                                place,
                                destLat,
                                destLng,
                                meetTimeMillis,
                                hostId,
                                retryCount + 1,
                                callback
                        );
                        return;
                    }

                    // 사용자 정보에서 방장 닉네임 가져오기
                    db.collection("users")
                            .document(hostId)
                            .get()
                            .addOnSuccessListener(userSnapshot -> {

                                String nickname =
                                        userSnapshot.getString("nickname");

                                if (nickname == null || nickname.trim().isEmpty()) {
                                    nickname = "방장";
                                }

                                long now = System.currentTimeMillis();

                                // 약속방 정보
                                Map<String, Object> roomData =
                                        new HashMap<>();

                                roomData.put("roomCode", roomCode);
                                roomData.put("roomName", roomName);
                                if (!place.isEmpty()) roomData.put("place", place);
                                roomData.put("destLatitude", destLat);
                                roomData.put("destLongitude", destLng);
                                roomData.put("meetTime", meetTimeMillis);
                                roomData.put("hostId", hostId);
                                roomData.put("status", "ACTIVE");

                                roomData.put(
                                        "expirationTime",
                                        meetTimeMillis + 30 * 60 * 1000L
                                );

                                roomData.put("createdAt", now);

                                // 방장 참여자 정보
                                Map<String, Object> hostMemberData =
                                        new HashMap<>();

                                hostMemberData.put("userId", hostId);
                                hostMemberData.put("nickname", nickname);
                                hostMemberData.put("status", "MOVING");
                                hostMemberData.put("joinedAt", now);

                                DocumentReference roomRef =
                                        db.collection("rooms")
                                                .document(roomCode);

                                DocumentReference hostMemberRef =
                                        roomRef.collection("members")
                                                .document(hostId);

                                // 방 정보와 방장 정보를 함께 저장
                                db.batch()
                                        .set(roomRef, roomData)
                                        .set(hostMemberRef, hostMemberData)
                                        .commit()
                                        .addOnSuccessListener(aVoid -> {
                                            Log.d(TAG, "방 생성 및 방장 등록 성공");
                                            callback.onSuccess(roomData);
                                        })
                                        .addOnFailureListener(callback::onFailure);

                            })
                            .addOnFailureListener(callback::onFailure);

                })
                .addOnFailureListener(callback::onFailure);
    }


    // ==============================
    // 약속방 참여 및 정보 조회
    // ==============================

    public void joinRoom(
            String roomCode,
            OnRoomCallback callback
    ) {
        if (roomCode == null || roomCode.trim().isEmpty()) {
            callback.onFailure(
                    new Exception("방 코드가 없습니다.")
            );
            return;
        }

        db.collection("rooms")
                .document(roomCode.toUpperCase())
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (!snapshot.exists()
                            || snapshot.getData() == null) {
                        callback.onFailure(
                                new Exception("존재하지 않는 방 코드입니다.")
                        );
                        return;
                    }

                    String status = snapshot.getString("status");

                    android.util.Log.e(
                            "DawagaRoom",
                            "roomCode=" + roomCode
                                    + ", status=" + status
                                    + ", closeReason=" + snapshot.getString("closeReason")
                    );

                    if (!"ACTIVE".equals(status)) {
                        callback.onFailure(new Exception("현재 참여할 수 없는 약속방입니다. status=" + status));
                        return;
                    }

                    callback.onSuccess(snapshot.getData());
                })
                .addOnFailureListener(callback::onFailure);
    }

    // ==============================
    // 내 위치 업데이트
    // ==============================

    public Task<Void> addRoomMember(String roomCode, String userId, String nickname) {
        DocumentReference roomRef = db.collection("rooms").document(roomCode.toUpperCase(Locale.ROOT));
        DocumentReference memberRef = roomRef.collection("members").document(userId);
        return db.runTransaction(transaction -> {
            if (!"ACTIVE".equals(transaction.get(roomRef).getString("status"))) {
                throw new IllegalStateException("약속방에 참여할 수 없습니다.");
            }
            if (!transaction.get(memberRef).exists()) {
                Map<String, Object> member = new HashMap<>();
                member.put("userId", userId);
                member.put("nickname", nickname);
                member.put("status", "MOVING");
                member.put("joinedAt", System.currentTimeMillis());
                transaction.set(memberRef, member);
                transaction.update(roomRef, "membershipVersion", FieldValue.increment(1L));
            }
            return null;
        });
    }

    public Task<Void> leaveRoom(String roomCode, String userId) {
        DocumentReference roomRef = db.collection("rooms").document(roomCode.toUpperCase(Locale.ROOT));
        DocumentReference memberRef = roomRef.collection("members").document(userId);
        return db.runTransaction(transaction -> {
            DocumentSnapshot room = transaction.get(roomRef);
            if (!room.exists()) return null;
            if (!"ACTIVE".equals(room.getString("status")) || userId.equals(room.getString("hostId"))) {
                throw new IllegalStateException("약속방에서 나갈 수 없습니다.");
            }
            if (transaction.get(memberRef).exists()) {
                transaction.delete(memberRef);
                transaction.update(roomRef, "membershipVersion", FieldValue.increment(1L));
            }
            return null;
        });
    }

    public Task<Void> deleteRoom(String roomCode, String userId) {
        DocumentReference roomRef = db.collection("rooms").document(roomCode.toUpperCase(Locale.ROOT));
        return roomRef.get(Source.SERVER).onSuccessTask(initialRoom ->
                roomRef.collection("members").get(Source.SERVER).onSuccessTask(members ->
                        db.<Void>runTransaction(transaction -> {
                            DocumentSnapshot room = transaction.get(roomRef);
                            if (!room.exists()) return null;
                            if (!"ACTIVE".equals(room.getString("status")) || !userId.equals(room.getString("hostId"))) {
                                throw new IllegalStateException("약속을 삭제할 수 없습니다.");
                            }
                            // Ensure the membership query still covers every participant.
                            if (!Objects.equals(initialRoom.getLong("membershipVersion"), room.getLong("membershipVersion"))
                                    || !Objects.equals(initialRoom.getLong("createdAt"), room.getLong("createdAt"))) {
                                throw new IllegalStateException("참가자 목록이 변경되었습니다.");
                            }
                            for (DocumentSnapshot member : members.getDocuments()) {
                                transaction.delete(member.getReference());
                            }
                            transaction.delete(roomRef);
                            return null;
                        })
                )
        );
    }

    public void updateMyLocation(
            String roomCode,
            String userId,
            String nickname,
            double lat,
            double lng,
            boolean isArrived
    ) {
        if (roomCode == null || userId == null) {
            return;
        }

        DocumentReference roomRef =
                db.collection("rooms")
                        .document(roomCode.toUpperCase());

        DocumentReference memberRef =
                roomRef.collection("members")
                        .document(userId);

        db.runTransaction(transaction -> {

            DocumentSnapshot roomSnapshot =
                    transaction.get(roomRef);

            if (!roomSnapshot.exists()
                    || !"ACTIVE".equals(
                    roomSnapshot.getString("status"))) {
                return false;
            }

            DocumentSnapshot memberSnapshot =
                    transaction.get(memberRef);

            if (!memberSnapshot.exists()
                    || "ARRIVED".equals(
                    memberSnapshot.getString("status"))) {
                return false;
            }

            Map<String, Object> memberData = new HashMap<>();

            memberData.put("userId", userId);
            memberData.put("nickname", nickname);
            memberData.put("latitude", lat);
            memberData.put("longitude", lng);

            memberData.put(
                    "status",
                    isArrived ? "ARRIVED" : "MOVING"
            );

            if (isArrived) {
                memberData.put(
                        "arrivedAt",
                        System.currentTimeMillis()
                );
            }

            transaction.set(
                    memberRef,
                    memberData,
                    SetOptions.merge()
            );

            return true;

        }).addOnSuccessListener(updated -> {

            if (updated) {
                Log.d(TAG, "위치 저장 성공");
            } else {
                Log.d(TAG, "방이 종료되었거나 이미 도착한 사용자입니다.");
            }

        }).addOnFailureListener(e ->
                Log.e(TAG, "위치 저장 실패", e)
        );
    }

    // ==============================
    // 방장 확인
    // ==============================

    public interface OnRoomHostListener {
        void onSuccess(String hostId);
        void onFailure(Exception e);
    }

    public void getRoomHostId(
            String roomCode,
            OnRoomHostListener listener
    ) {
        db.collection("rooms")
                .document(roomCode.toUpperCase())
                .get()
                .addOnSuccessListener(snapshot -> {

                    if (snapshot.exists()) {

                        String hostId = snapshot.getString("hostId");

                        if (hostId != null) {
                            listener.onSuccess(hostId);
                        } else {
                            listener.onFailure(
                                    new Exception("방장 정보를 찾을 수 없습니다.")
                            );
                        }

                    } else {
                        listener.onFailure(
                                new Exception("존재하지 않는 방입니다.")
                        );
                    }
                })
                .addOnFailureListener(listener::onFailure);
    }

    // ==============================
    // 방 상태 실시간 감지
    // ==============================

    public interface OnRoomStatusListener {
        void onStatusChanged(String status);
    }

    public void listenRoomStatus(
            String roomCode,
            OnRoomStatusListener listener
    ) {
        listenRoomDetails(roomCode, room -> {
            String status = room.getString("status");
            if (status != null) listener.onStatusChanged(status);
        });
    }

    public void listenRoomDetails(String roomCode, Consumer<DocumentSnapshot> listener) {
        listenRoomDetails(roomCode, listener, () -> {});
    }

    public void listenRoomDetails(String roomCode, Consumer<DocumentSnapshot> listener, Runnable onMissing) {
        if (roomListener != null) {
            roomListener.remove();
            roomListener = null;
        }

        roomListener = db.collection("rooms")
                .document(roomCode.trim().toUpperCase(Locale.ROOT))
                .addSnapshotListener(MetadataChanges.INCLUDE, (snapshot, error) -> {

                    if (error != null) {
                        Log.e(TAG, "방 상태 감지 실패", error);
                        return;
                    }

                    if (snapshot == null) return;
                    if (snapshot.exists()) {
                        listener.accept(snapshot);
                    } else if (!snapshot.getMetadata().isFromCache() && !snapshot.getMetadata().hasPendingWrites()) {
                        onMissing.run();
                    }
                });
    }

    public static boolean canEditRoom(String userId, String hostId, String status, long meetTime, long now) {
        return userId != null && !userId.isEmpty() && userId.equals(hostId)
                && "ACTIVE".equals(status) && meetTime > 0
                && !LocationRules.isShareWindow(now, meetTime);
    }

    public void updateRoomDetails(String roomCode, String userId, String title, String date,
                                  String time, String place, double lat, double lng,
                                  long meetTime, OnRoomCallback callback) {
        DocumentReference roomRef = db.collection("rooms").document(roomCode.trim().toUpperCase(Locale.ROOT));
        db.runTransaction(transaction -> {
            DocumentSnapshot room = transaction.get(roomRef);
            Long currentTime = room.getLong("meetTime");
            long now = System.currentTimeMillis();
            if (!room.exists() || currentTime == null
                    || !canEditRoom(userId, room.getString("hostId"), room.getString("status"), currentTime, now)
                    || LocationRules.isShareWindow(now, meetTime)) {
                throw new FirebaseFirestoreException("약속을 수정할 수 있는 시간이 지났거나 방장이 아니에요.",
                        FirebaseFirestoreException.Code.FAILED_PRECONDITION);
            }

            Map<String, Object> changes = new HashMap<>();
            changes.put("roomName", title);
            changes.put("date", date);
            changes.put("time", time);
            changes.put("place", place);
            changes.put("destLatitude", lat);
            changes.put("destLongitude", lng);
            changes.put("meetTime", meetTime);
            changes.put("expirationTime", LocationRules.shareEndMillis(meetTime));
            transaction.update(roomRef, changes);
            return changes;
        }).addOnSuccessListener(callback::onSuccess).addOnFailureListener(callback::onFailure);
    }

    // ==============================
    // 약속방 마감
    // ==============================

    public interface OnRoomClosedListener {
        void onSuccess();
        void onFailure(Exception e);
    }

    public void closeRoom(
            String roomCode,
            String requesterId,
            OnRoomClosedListener listener
    ) {
        if (roomCode == null || requesterId == null) {
            listener.onFailure(
                    new Exception("방 정보 또는 사용자 정보가 없습니다.")
            );
            return;
        }

        DocumentReference roomRef =
                db.collection("rooms")
                        .document(roomCode.toUpperCase());

        // 1단계: 방장 확인 및 CLOSING 변경
        db.runTransaction(transaction -> {

            DocumentSnapshot roomSnapshot =
                    transaction.get(roomRef);

            if (!roomSnapshot.exists()) {
                throw new IllegalStateException(
                        "존재하지 않는 약속방입니다."
                );
            }

            String hostId = roomSnapshot.getString("hostId");
            String status = roomSnapshot.getString("status");

            if (!requesterId.equals(hostId)) {
                throw new IllegalStateException(
                        "방장만 약속을 종료할 수 있습니다."
                );
            }

            if (!"ACTIVE".equals(status)) {
                throw new IllegalStateException(
                        "이미 종료되었거나 마감 처리 중인 약속입니다."
                );
            }

            Object meetTimeValue = roomSnapshot.get("meetTime");
            long meetTime = meetTimeValue instanceof Number ? ((Number) meetTimeValue).longValue() : 0L;
            long now = System.currentTimeMillis();
            if (meetTime > now) {
                throw new IllegalStateException("약속 시간이 되면 마감할 수 있습니다.");
            }

            transaction.update(
                    roomRef,
                    "status", "CLOSING",
                    "closingAt", now
            );

            return meetTime;

        }).addOnSuccessListener(meetTime -> {

            // 2단계: 멤버 정보 조회
            roomRef.collection("members")
                    .get()
                    .addOnSuccessListener(memberSnapshots -> {

                        List<Map<String, Object>> finalResults =
                                new ArrayList<>();

                        for (DocumentSnapshot memberSnapshot :
                                memberSnapshots.getDocuments()) {

                            Map<String, Object> member =
                                    memberSnapshot.getData();

                            if (member == null) {
                                continue;
                            }

                            Map<String, Object> result =
                                    new HashMap<>(member);

                            result.put(
                                    "userId",
                                    memberSnapshot.getId()
                            );

                            Object arrivedAtValue =
                                    member.get("arrivedAt");

                            if ("ARRIVED".equals(member.get("status"))
                                    && arrivedAtValue instanceof Number) {

                                long arrivedAt =
                                        ((Number) arrivedAtValue).longValue();

                                result.put(
                                        "resultStatus",
                                        arrivedAt <= meetTime
                                                ? "ON_TIME"
                                                : "LATE"
                                );

                            } else {
                                result.put("resultStatus", "NO_SHOW");
                            }

                            finalResults.add(result);
                        }

                        // 3단계: 결과 저장 및 CLOSED 변경
                        Map<String, Object> closeData =
                                new HashMap<>();

                        long now = System.currentTimeMillis();

                        closeData.put("status", "CLOSED");
                        closeData.put("closedBy", requesterId);
                        closeData.put("closeReason", "HOST_MANUAL");
                        closeData.put("closedAt", now);
                        closeData.put("finalResults", finalResults);
                        closeData.put("resultsSavedAt", now);

                        roomRef.update(closeData)
                                .addOnSuccessListener(aVoid -> {
                                    Log.d(
                                            TAG,
                                            "수동 마감 및 최종 결과 저장 완료"
                                    );
                                    listener.onSuccess();
                                })
                                .addOnFailureListener(e ->
                                        restoreRoomAfterCloseFailure(
                                                roomRef,
                                                listener,
                                                e
                                        )
                                );

                    })
                    .addOnFailureListener(e ->
                            restoreRoomAfterCloseFailure(
                                    roomRef,
                                    listener,
                                    e
                            )
                    );

        }).addOnFailureListener(listener::onFailure);
    }


// ==============================
// 전원 도착 시 자동 약속방 종료
// ==============================

    public void autoCloseRoomIfAllArrived(String roomCode) {

        if (roomCode == null || roomCode.trim().isEmpty()) {
            return;
        }

        DocumentReference roomRef = db.collection("rooms")
                .document(roomCode.toUpperCase());

        // 1. 약속방 정보 확인
        roomRef.get().addOnSuccessListener(roomSnapshot -> {

            if (!roomSnapshot.exists()
                    || !"ACTIVE".equals(roomSnapshot.getString("status"))) {
                return;
            }

            Object meetTimeValue = roomSnapshot.get("meetTime");

            long meetTime = meetTimeValue instanceof Number
                    ? ((Number) meetTimeValue).longValue()
                    : 0L;

            // 2. 전체 참여자 정보 조회
            roomRef.collection("members")
                    .get()
                    .addOnSuccessListener(memberSnapshots -> {

                        if (memberSnapshots.isEmpty()) {
                            return;
                        }

                        List<Map<String, Object>> finalResults =
                                new ArrayList<>();

                        // 3. 모든 참여자가 도착했는지 확인
                        for (DocumentSnapshot memberSnapshot
                                : memberSnapshots.getDocuments()) {

                            Map<String, Object> member =
                                    memberSnapshot.getData();

                            if (member == null
                                    || !"ARRIVED".equals(member.get("status"))) {
                                return;
                            }

                            Map<String, Object> result =
                                    new HashMap<>(member);

                            result.put("userId", memberSnapshot.getId());

                            Object arrivedAtValue = member.get("arrivedAt");

                            long arrivedAt = arrivedAtValue instanceof Number
                                    ? ((Number) arrivedAtValue).longValue()
                                    : System.currentTimeMillis();

                            result.put(
                                    "resultStatus",
                                    arrivedAt <= meetTime ? "ON_TIME" : "LATE"
                            );

                            finalResults.add(result);
                        }

                        // 4. 트랜잭션으로 중복 종료 방지
                        db.runTransaction(transaction -> {

                            DocumentSnapshot currentRoom =
                                    transaction.get(roomRef);

                            if (!currentRoom.exists()
                                    || !"ACTIVE".equals(
                                    currentRoom.getString("status"))) {
                                return false;
                            }

                            long now = System.currentTimeMillis();

                            Map<String, Object> closeData = new HashMap<>();

                            closeData.put("status", "CLOSED");
                            closeData.put("closedBy", "SYSTEM");
                            closeData.put("closeReason", "ALL_ARRIVED");
                            closeData.put("closedAt", now);
                            closeData.put("finalResults", finalResults);
                            closeData.put("resultsSavedAt", now);

                            transaction.update(roomRef, closeData);

                            return true;

                        }).addOnSuccessListener(closed -> {

                            if (closed) {
                                Log.d(TAG, "전원 도착으로 약속 자동 종료");
                            }

                        }).addOnFailureListener(e ->
                                Log.e(TAG, "자동 약속 종료 실패", e)
                        );

                    })
                    .addOnFailureListener(e ->
                            Log.e(TAG, "참여자 정보 조회 실패", e)
                    );

        }).addOnFailureListener(e ->
                Log.e(TAG, "약속방 정보 조회 실패", e)
        );
    }

    // ==============================
// 약속 시간 + 30분 경과 시 자동 종료
// ==============================

    public void autoCloseRoomAfterExpiration(String roomCode) {

        if (roomCode == null || roomCode.trim().isEmpty()) {
            return;
        }

        DocumentReference roomRef = db.collection("rooms")
                .document(roomCode.toUpperCase());

        db.runTransaction(transaction -> {

            DocumentSnapshot roomSnapshot =
                    transaction.get(roomRef);

            if (!roomSnapshot.exists()
                    || !"ACTIVE".equals(roomSnapshot.getString("status"))) {
                return false;
            }

            Object expirationValue =
                    roomSnapshot.get("expirationTime");

            if (!(expirationValue instanceof Number)) {
                return false;
            }

            long expirationTime =
                    ((Number) expirationValue).longValue();

            if (System.currentTimeMillis() < expirationTime) {
                return false;
            }

            Map<String, Object> closeData = new HashMap<>();

            closeData.put("status", "CLOSING");
            closeData.put("closingAt", System.currentTimeMillis());

            transaction.update(roomRef, closeData);

            return true;

        }).addOnSuccessListener(closing -> {

            if (!closing) {
                return;
            }

            // 최종 결과 생성
            roomRef.get().addOnSuccessListener(roomSnapshot -> {

                Object meetTimeValue = roomSnapshot.get("meetTime");

                long meetTime = meetTimeValue instanceof Number
                        ? ((Number) meetTimeValue).longValue()
                        : 0L;

                roomRef.collection("members")
                        .get()
                        .addOnSuccessListener(memberSnapshots -> {

                            List<Map<String, Object>> finalResults =
                                    new ArrayList<>();

                            for (DocumentSnapshot memberSnapshot :
                                    memberSnapshots.getDocuments()) {

                                Map<String, Object> member =
                                        memberSnapshot.getData();

                                if (member == null) {
                                    continue;
                                }

                                Map<String, Object> result =
                                        new HashMap<>(member);

                                result.put("userId", memberSnapshot.getId());

                                Object arrivedAtValue =
                                        member.get("arrivedAt");

                                if ("ARRIVED".equals(member.get("status"))
                                        && arrivedAtValue instanceof Number) {

                                    long arrivedAt =
                                            ((Number) arrivedAtValue).longValue();

                                    result.put(
                                            "resultStatus",
                                            arrivedAt <= meetTime
                                                    ? "ON_TIME"
                                                    : "LATE"
                                    );

                                } else {
                                    result.put("resultStatus", "NO_SHOW");
                                }

                                finalResults.add(result);
                            }

                            long now = System.currentTimeMillis();

                            Map<String, Object> closeData =
                                    new HashMap<>();

                            closeData.put("status", "CLOSED");
                            closeData.put("closedBy", "SYSTEM");
                            closeData.put("closeReason", "TIME_LIMIT");
                            closeData.put("closedAt", now);
                            closeData.put("finalResults", finalResults);
                            closeData.put("resultsSavedAt", now);

                            roomRef.update(closeData)
                                    .addOnSuccessListener(aVoid ->
                                            Log.d(TAG, "약속 시간 경과로 자동 종료 완료")
                                    )
                                    .addOnFailureListener(e ->
                                            Log.e(TAG, "자동 종료 결과 저장 실패", e)
                                    );

                        })
                        .addOnFailureListener(e ->
                                Log.e(TAG, "참여자 정보 조회 실패", e)
                        );

            }).addOnFailureListener(e ->
                    Log.e(TAG, "약속방 정보 조회 실패", e)
            );

        }).addOnFailureListener(e ->
                Log.e(TAG, "약속 자동 종료 실패", e)
        );
    }

    // 마감 실패 시 ACTIVE로 복구
    private void restoreRoomAfterCloseFailure(
            DocumentReference roomRef,
            OnRoomClosedListener listener,
            Exception originalError
    ) {
        roomRef.get()
                .addOnSuccessListener(snapshot -> {

                    if (snapshot.exists()
                            && "CLOSING".equals(
                            snapshot.getString("status"))) {

                        roomRef.update("status", "ACTIVE")
                                .addOnCompleteListener(task -> {

                                    if (!task.isSuccessful()) {
                                        Log.e(
                                                TAG,
                                                "방 상태 복구 실패",
                                                task.getException()
                                        );
                                    }

                                    listener.onFailure(originalError);
                                });

                    } else {
                        listener.onFailure(originalError);
                    }
                })
                .addOnFailureListener(e -> {
                    Log.e(TAG, "방 상태 확인 실패", e);
                    listener.onFailure(originalError);
                });
    }

    // ==============================
    // 참여자 실시간 수신
    // ==============================

    public interface OnMembersUpdatedListener {
        void onMembersUpdated(List members);
    }

    public void listenRoomMembers(
            String roomCode,
            OnMembersUpdatedListener listener
    ) {
        if (membersListener != null) {
            membersListener.remove();
        }

        membersListener =
                db.collection("rooms")
                        .document(roomCode.toUpperCase())
                        .collection("members")
                        .addSnapshotListener((snapshots, e) -> {

                            if (e != null) {
                                Log.e(TAG, "멤버 수신 오류", e);
                                return;
                            }

                            if (snapshots == null) {
                                return;
                            }

                            List memberList = new ArrayList<>();

                            for (DocumentSnapshot doc :
                                    snapshots.getDocuments()) {

                                if (doc.getData() != null) {
                                    memberList.add(doc.getData());
                                }
                            }

                            // 참여자 목록 전달
                            listener.onMembersUpdated(memberList);

                            // 모든 참여자가 도착했는지 확인
                            autoCloseRoomIfAllArrived(roomCode);
                        });
    }

    // ==============================
    // 최종 결과 실시간 수신
    // ==============================

    public interface OnFinalResultsListener {
        void onResultsUpdated(
                List<Map<String, Object>> results
        );
    }

    public void listenFinalResults(
            String roomCode,
            OnFinalResultsListener listener
    ) {
        if (resultsListener != null) {
            resultsListener.remove();
        }

        resultsListener =
                db.collection("rooms")
                        .document(roomCode.toUpperCase())
                        .addSnapshotListener((snapshot, e) -> {

                            if (e != null) {
                                Log.e(TAG, "최종 결과 수신 오류", e);
                                return;
                            }

                            if (snapshot == null || !snapshot.exists()) {
                                return;
                            }

                            List<Map<String, Object>> results =
                                    new ArrayList<>();

                            Object value = snapshot.get("finalResults");

                            if (value instanceof List<?>) {

                                for (Object item : (List<?>) value) {

                                    if (item instanceof Map<?, ?>) {

                                        Map<String, Object> result =
                                                new HashMap<>();

                                        for (Map.Entry<?, ?> entry :
                                                ((Map<?, ?>) item).entrySet()) {

                                            if (entry.getKey() instanceof String) {
                                                result.put(
                                                        (String) entry.getKey(),
                                                        entry.getValue()
                                                );
                                            }
                                        }

                                        results.add(result);
                                    }
                                }
                            }

                            listener.onResultsUpdated(results);
                        });
    }

    // ==============================
    // 리스너 해제
    // ==============================

    public void stopListening() {

        if (membersListener != null) {
            membersListener.remove();
            membersListener = null;
        }

        if (roomListener != null) {
            roomListener.remove();
            roomListener = null;
        }

        if (resultsListener != null) {
            resultsListener.remove();
            resultsListener = null;
        }
    }
}
