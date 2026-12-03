package me.reil.voidrift.models;

import org.bukkit.Location;
import org.bukkit.entity.Player;

final class ModelAccess {
    private ModelAccess() {}
    static boolean admin(Player player){return player.hasPermission("voidrift.admin");}
    static boolean canBuild(Player player,Location at){return net.enelson.sopli.lib.SopLib.getInstance().getProtectionService().canBuild(player,at);}
}
