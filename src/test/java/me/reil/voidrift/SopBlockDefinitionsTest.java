package me.reil.voidrift;

import static org.junit.Assert.*;

import me.reil.voidrift.config.StrictYaml;

import org.bukkit.Material;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.Test;

import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.zip.*;

public class SopBlockDefinitionsTest {
    @Test
    public void everyBundledChestHasConfigurableBodyLidAndBackHinge() throws Exception {
        YamlConfiguration definitions =
                StrictYaml.load(new File("src/main/resources/sopcustomblocks-chests.yml"));
        YamlConfiguration models = StrictYaml.load(new File("src/main/resources/models.yml"));
        try (ZipFile pack = new ZipFile("src/main/resources/models-resourcepack.zip")) {
            for (String id : definitions.getKeys(false)) {
                String path = "models." + id + "_animated";
                assertEquals(id, models.getString(path + ".custom-block"));
                assertEquals(
                        2, models.getConfigurationSection(path + ".parts").getKeys(false).size());
                for (String part : Arrays.asList("body", "lid")) {
                    String item = models.getString(path + ".parts." + part + ".item-model");
                    String itemPath = "assets/" + item.replace(":", "/items/") + ".json";
                    assertNotNull(itemPath, pack.getEntry(itemPath));
                    YamlConfiguration itemDef =
                            StrictYaml.parse(
                                    new String(
                                            read(pack.getInputStream(pack.getEntry(itemPath))),
                                            StandardCharsets.UTF_8));
                    String mesh = itemDef.getString("model.model");
                    String meshPath = "assets/" + mesh.replace(":", "/models/") + ".json";
                    assertNotNull(meshPath, pack.getEntry(meshPath));
                }
                // FIXED transform rotates the source mesh by 180 degrees: back hinge has negative
                // Z.
                double hinge = models.getDouble(path + ".parts.lid.pivot.z");
                double angle = models.getDouble(path + ".parts.lid.open.rotation-x");
                assertTrue("Hinge must remain behind the front", hinge < 0);
                assertTrue(
                        "Front edge must rise, rather than descend",
                        Math.sin(Math.toRadians(angle)) < 0);
                assertTrue(models.getInt(path + ".animation.open-ticks") > 1);
            }
        }
    }

    @Test
    public void shippedChestItemsArePlaceableAndTheirModelsExist() throws Exception {
        YamlConfiguration definitions =
                StrictYaml.load(new File("src/main/resources/sopcustomblocks-chests.yml"));
        assertEquals(8, definitions.getKeys(false).size());
        try (ZipFile pack = new ZipFile("src/main/resources/models-resourcepack.zip")) {
            for (String id : definitions.getKeys(false)) {
                Material material = Material.matchMaterial(definitions.getString(id + ".material"));
                assertNotNull(id, material);
                assertTrue(id + " must fire BlockPlaceEvent", material.isBlock());
                assertFalse(material.isAir());
                String path =
                        "assets/minecraft/items/"
                                + material.name().toLowerCase(Locale.ROOT)
                                + ".json";
                assertNotNull(path, pack.getEntry(path));
                String text =
                        new String(
                                read(pack.getInputStream(pack.getEntry(path))),
                                StandardCharsets.UTF_8);
                YamlConfiguration selector = StrictYaml.parse(text);
                boolean found = false;
                for (Map<?, ?> choice : selector.getMapList("model.cases")) {
                    if (!String.valueOf(definitions.getInt(id + ".model"))
                            .equals(choice.get("when"))) continue;
                    found = true;
                    String model = String.valueOf(((Map<?, ?>) choice.get("model")).get("model"));
                    assertNotNull(
                            model,
                            pack.getEntry("assets/" + model.replace(":", "/models/") + ".json"));
                }
                assertTrue("Model mapping missing for " + id, found);
            }
            assertNotNull(pack.getEntry("assets/minecraft/items/paper.json"));
            assertNotNull(pack.getEntry("assets/minecraft/models/item/stone.json"));
        }
    }

    private static byte[] read(InputStream input) throws IOException {
        try (InputStream in = input;
                ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int length;
            while ((length = in.read(buffer)) != -1) out.write(buffer, 0, length);
            return out.toByteArray();
        }
    }
}
