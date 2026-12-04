package me.reil.voidrift.objective;

import org.bukkit.Location;

/** Explicit syntax avoids silently interpreting an arbitrary target as coordinates. */
public final class LocationTarget {
    private final String world;
    private final double x, y, z, radius;

    private LocationTarget(String world, double x, double y, double z, double radius) {
        this.world = world;
        this.x = x;
        this.y = y;
        this.z = z;
        this.radius = radius;
    }

    public static LocationTarget parse(String value) {
        try {
            String[] parts = value.split(",");
            if (parts.length != 5 || parts[0].trim().isEmpty())
                throw new IllegalArgumentException();
            double x = Double.parseDouble(parts[1]),
                    y = Double.parseDouble(parts[2]),
                    z = Double.parseDouble(parts[3]),
                    r = Double.parseDouble(parts[4]);
            if (!Double.isFinite(x)
                    || !Double.isFinite(y)
                    || !Double.isFinite(z)
                    || !Double.isFinite(r)
                    || r <= 0
                    || r > 1000) throw new IllegalArgumentException();
            return new LocationTarget(parts[0].trim(), x, y, z, r);
        } catch (RuntimeException e) {
            throw new IllegalArgumentException(
                    "REACH_LOCATION.target: expected world,x,y,z,radius (radius 0..1000)");
        }
    }

    public Location location() {
        org.bukkit.World targetWorld = org.bukkit.Bukkit.getWorld(world);
        return targetWorld == null ? null : new Location(targetWorld, x, y, z);
    }

    public boolean contains(Location at) {
        if (at == null || at.getWorld() == null || !world.equals(at.getWorld().getName()))
            return false;
        double dx = at.getX() - x, dy = at.getY() - y, dz = at.getZ() - z;
        return dx * dx + dy * dy + dz * dz <= radius * radius;
    }
}
