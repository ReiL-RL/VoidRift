package me.reil.voidrift.navigation;

/** Heading-relative ribbon; no coordinates or hidden task locations are exposed. */
public final class NavigationRibbon {
    private NavigationRibbon() {}

    public static double relative(double yaw, double dx, double dz) {
        double bearing = Math.toDegrees(Math.atan2(-dx, dz));
        double angle = (bearing - yaw) % 360;
        if (angle > 180) angle -= 360;
        if (angle <= -180) angle += 360;
        return angle;
    }

    public static String title(float yaw, double dx, double dy, double dz, boolean packed) {
        double angle = relative(yaw, dx, dz);
        int marker = (int) Math.round(Math.max(-90, Math.min(90, angle)) / 6.0) + 15;
        long distance = Math.round(Math.sqrt(dx * dx + dy * dy + dz * dz));
        int sideWidth = String.valueOf(distance).length() * 6 + 14;
        StringBuilder text = new StringBuilder();
        // Keep the ruler's centre on the crosshair instead of shifting it left by the distance
        // label.
        for (int i = 0; i < (packed ? sideWidth : Math.round(sideWidth / 4f)); i++)
            text.append(packed ? '\ue426' : ' ');
        for (int i = 0; i < 31; i++) {
            if (i == marker)
                text.append("§6")
                        .append(
                                packed
                                        ? (Math.abs(angle) > 90
                                                ? (angle < 0 ? '\ue424' : '\ue425')
                                                : '\ue423')
                                        : (angle < -90 ? '«' : angle > 90 ? '»' : '◆'));
            else if (i == 15) text.append("§f").append(packed ? '\ue422' : '│');
            else
                text.append("§8")
                        .append(
                                packed
                                        ? (i % 5 == 0 ? '\ue421' : '\ue420')
                                        : (i % 5 == 0 ? '┊' : '─'));
        }
        return text.append(" §f").append(distance).append(" м").toString();
    }
}
