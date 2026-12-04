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
