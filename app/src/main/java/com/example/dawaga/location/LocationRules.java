package com.example.dawaga.location;

import android.location.Location;

import java.util.Locale;

/**
 * 위치 공유 규칙과 계산 모음.
 *
 * distanceMeters만 안드로이드 API(Location.distanceBetween)를 쓰므로 계측 테스트
 * (androidTest)에서 확인하고, 나머지는 JVM 단위 테스트(test)에서 확인한다.
 *
 * - 공유 시작: 약속 10분 전부터 (기획서 v2 기능 6)
 * - 공유 종료: 약속 시각 30분 뒤 자동 중단 (팀 확정 전 임시값)
 * - 도착 판정: 약속 장소 반경 50m 이내 (기획서 v2 기능 9)
 * - 추정 시간: 도보 분당 80m(시속 4.8km) 기준 직선거리로 계산 (MemberStatusAdapter와 같은 값)
 */
public final class LocationRules {

    /** 약속 몇 분 전부터 위치를 공유할지 */
    public static final long SHARE_START_BEFORE_MS = 10 * 60 * 1000L;

    /**
     * 약속 시각 몇 분 뒤에 위치 공유를 자동으로 멈출지.
     * 지각한 사람이 도착할 시간을 두되, 위치가 필요 이상 오래 공유되지 않게 하는 값 (팀 확정 전 임시값)
     */
    public static final long SHARE_END_AFTER_MS = 30 * 60 * 1000L;

    /** 이 거리(m) 안으로 들어오면 도착 */
    public static final double ARRIVAL_RADIUS_M = 200.0;

    /** 추정 시간 계산용 도보 속도(m/분). 도착 현황 목록(MemberStatusAdapter)과 맞춤 */
    public static final double WALKING_METERS_PER_MIN = 80.0;

    /** 오차가 이보다 큰 좌표는 버린다(m). 대략적 위치만 허용된 경우 등 */
    public static final float MAX_ACCURACY_M = 100f;

    private LocationRules() {
    }

    /** 두 좌표 사이 직선거리(m). Location.distanceBetween (WGS84 타원체 기준) */
    public static double distanceMeters(double lat1, double lng1, double lat2, double lng2) {
        float[] result = new float[1];
        Location.distanceBetween(lat1, lng1, lat2, lng2, result);
        return result[0];
    }

    /** 남은 거리로 추정 소요 시간(분, 올림). 도착 반경 안이면 0 */
    public static int estimateMinutes(double distanceM) {
        if (distanceM <= ARRIVAL_RADIUS_M) {
            return 0;
        }
        return (int) Math.ceil(distanceM / WALKING_METERS_PER_MIN);
    }

    public static boolean isArrived(double distanceM) {
        return distanceM <= ARRIVAL_RADIUS_M;
    }

    /** 지금이 위치 공유 구간인지 (약속 10분 전부터) */
    public static boolean isShareWindow(long nowMillis, long meetTimeMillis) {
        return nowMillis >= meetTimeMillis - SHARE_START_BEFORE_MS;
    }

    /** 위치 공유가 자동으로 끝나는 시각(ms) = 약속 시각 + 30분 */
    public static long shareEndMillis(long meetTimeMillis) {
        return meetTimeMillis + SHARE_END_AFTER_MS;
    }

    /** 공유가 끝났는지. 약속 시각을 모르면(0 이하) 끝나지 않은 것으로 본다 */
    public static boolean isShareEnded(long nowMillis, long meetTimeMillis) {
        return meetTimeMillis > 0 && nowMillis >= shareEndMillis(meetTimeMillis);
    }

    /** 공유 종료까지 남은 시간(ms). 약속 시각을 모르면 -1, 이미 끝났으면 0 */
    public static long remainingUntilShareEnd(long nowMillis, long meetTimeMillis) {
        if (meetTimeMillis <= 0) {
            return -1L;
        }
        return Math.max(0L, shareEndMillis(meetTimeMillis) - nowMillis);
    }

    /** 좌표 오차가 판정에 쓸 만한지. 오차 정보가 없으면(0 이하) 그대로 사용 */
    public static boolean isUsableFix(float accuracyM) {
        return accuracyM <= 0f || accuracyM <= MAX_ACCURACY_M;
    }

    /** 화면 표시용: 1km 미만은 "350m", 이상은 "1.2km" */
    public static String formatDistance(double distanceM) {
        if (distanceM < 1000) {
            return Math.round(distanceM) + "m";
        }
        return String.format(Locale.KOREA, "%.1fkm", distanceM / 1000.0);
    }
}
