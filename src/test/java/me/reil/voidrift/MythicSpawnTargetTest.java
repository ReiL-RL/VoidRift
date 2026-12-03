package me.reil.voidrift;

import static org.junit.Assert.*;
import static org.mockito.Mockito.*;

import me.reil.voidrift.integration.MythicMobsHook;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.junit.Test;
import org.mockito.MockedStatic;

import java.lang.reflect.Field;

public class MythicSpawnTargetTest {
    public static final class Manager {
        final Entity entity = mock(Entity.class);

        public Entity spawnMob(String id, Location location) {
            return entity;
        }
    }

    @Test
    public void spawnMethodIsInvokedOnItsManagerRatherThanPluginSingleton() throws Exception {
        try (MockedStatic<Bukkit> ignored = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            MythicMobsHook hook = new MythicMobsHook(mock(VoidRiftPlugin.class));
            Manager manager = new Manager();
            set(hook, "available", true);
            set(hook, "spawnTarget", manager);
            set(hook, "mythicMobsInstance", new Object());
            set(
                    hook,
                    "spawnMobMethod",
                    Manager.class.getMethod("spawnMob", String.class, Location.class));
            assertSame(manager.entity, hook.spawnMob("Guard", null));
        }
    }

    private void set(Object value, String name, Object setting) throws Exception {
        Field field = value.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(value, setting);
    }
}
