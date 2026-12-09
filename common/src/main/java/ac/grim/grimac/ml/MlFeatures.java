package ac.grim.grimac.ml;

import java.util.List;

public final class MlFeatures {
    public static final int VERSION = 1;
    public static final int FLAGS_TOTAL_PER_MIN = 0;
    public static final int FLAGS_RECENT_10S = 1;
    public static final int FLAGS_RECENT_60S = 2;
    public static final int FLAGS_UNIQUE_60S = 3;
    public static final int FLAGS_COMBAT_RATIO = 4;
    public static final int FLAGS_MOVEMENT_RATIO = 5;
    public static final int FLAGS_PACKET_RATIO = 6;
    public static final int FLAGS_INVENTORY_RATIO = 7;
    public static final int FLAGS_WORLD_RATIO = 8;
    public static final int AVG_VIOLATION = 9;
    public static final int MAX_VIOLATION = 10;
    public static final int VIOLATION_TREND = 11;
    public static final int CPS_AVG = 12;
    public static final int CPS_PEAK = 13;
    public static final int ATTACK_INTERVAL_MEAN = 14;
    public static final int ATTACK_INTERVAL_STD = 15;
    public static final int ATTACK_INTERVAL_CV = 16;
    public static final int ATTACK_BURSTINESS = 17;
    public static final int AIM_YAW_ABS_MEAN = 18;
    public static final int AIM_PITCH_ABS_MEAN = 19;
    public static final int AIM_YAW_STD = 20;
    public static final int AIM_PITCH_STD = 21;
    public static final int AIM_YAW_ENTROPY = 22;
    public static final int AIM_PITCH_ENTROPY = 23;
    public static final int AIM_SNAP_RATE = 24;
    public static final int AIM_ACCELERATION_MEAN = 25;
    public static final int ROTATION_GCD_MEAN = 26;
    public static final int ROTATION_GCD_STD = 27;
    public static final int SPEED_HORIZONTAL_MEAN = 28;
    public static final int SPEED_HORIZONTAL_STD = 29;
    public static final int SPEED_VERTICAL_MEAN = 30;
    public static final int SPRINT_RATIO = 31;
    public static final int JUMP_RATE = 32;
    public static final int PING = 33;
    public static final int PING_JITTER = 34;
    public static final int INVENTORY_OPEN_RATE = 35;
    public static final int INVENTORY_CLICK_RATE = 36;
    public static final int ITEM_DROP_RATE = 37;
    public static final int ITEM_PICKUP_RATE = 38;
    public static final int SESSION_MINUTES = 39;
    public static final int TEAMMATE_CONFIDENCE_MAX = 40;
    public static final int SAME_TEAM_RATIO = 41;
    public static final int ATTACKS_PER_MIN = 42;
    public static final int TIME_SINCE_LAST_FLAG = 43;
    public static final int MOVEMENT_OFFSET_MEAN = 44;
    public static final int MOVEMENT_OFFSET_MAX = 45;
    public static final int COMBAT_HIT_ACCURACY = 46;
    public static final int ROTATION_CONSISTENCY = 47;

    public static final List<String> NAMES = List.of(
            "flags_total_per_min",
            "flags_recent_10s",
            "flags_recent_60s",
            "flags_unique_60s",
            "flags_combat_ratio",
            "flags_movement_ratio",
            "flags_packet_ratio",
            "flags_inventory_ratio",
            "flags_world_ratio",
            "avg_violation",
            "max_violation",
            "violation_trend",
            "cps_avg",
            "cps_peak",
            "attack_interval_mean",
            "attack_interval_std",
            "attack_interval_cv",
            "attack_burstiness",
            "aim_yaw_abs_mean",
            "aim_pitch_abs_mean",
            "aim_yaw_std",
            "aim_pitch_std",
            "aim_yaw_entropy",
            "aim_pitch_entropy",
            "aim_snap_rate",
            "aim_acceleration_mean",
            "rotation_gcd_mean",
            "rotation_gcd_std",
            "speed_horizontal_mean",
            "speed_horizontal_std",
            "speed_vertical_mean",
            "sprint_ratio",
            "jump_rate",
            "ping",
            "ping_jitter",
            "inventory_open_rate",
            "inventory_click_rate",
            "item_drop_rate",
            "item_pickup_rate",
            "session_minutes",
            "teammate_confidence_max",
            "same_team_ratio",
            "attacks_per_min",
            "time_since_last_flag",
            "movement_offset_mean",
            "movement_offset_max",
            "combat_hit_accuracy",
            "rotation_consistency"
    );

    public static final int SIZE = NAMES.size();

    private MlFeatures() {
    }

    public static String name(int index) {
        return index >= 0 && index < NAMES.size() ? NAMES.get(index) : "feature_" + index;
    }
}
