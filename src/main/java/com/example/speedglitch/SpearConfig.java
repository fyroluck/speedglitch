package com.example.speedglitch;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/** Saved as config/speedglitch.json. Edit it, then run "/givespear reload". */
public class SpearConfig {
    public String commandName = "givespear"; // needs a restart to change
    public String itemName = "Phantom Spear";
    public String itemId = "minecraft:diamond_spear";

    public double baseDamagePerSpeed = 8.0;  // per block/tick above sprint speed
    public double damageMultiplier = 1.0;
    public double maxBonusDamage = 12.0;
    public double snapStrikeDamage = 5.0;    // hit dealt when a long dash arrives

    public double dashImpulse = 1.8;
    public double maxSnapDistance = 12.0;
    public int cooldownTicks = 60;

    public boolean ghostModeEnabled = false;
    public int ghostTicks = 12;
    public double rubberBandChance = 0.0;    // 0.1 = 10% of dashes snap you back

    private static SpearConfig instance = new SpearConfig();

    public static SpearConfig get() {
        return instance;
    }

    public static void load() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path path = FabricLoader.getInstance().getConfigDir().resolve("speedglitch.json");
        try {
            if (Files.exists(path)) {
                SpearConfig loaded = gson.fromJson(Files.readString(path), SpearConfig.class);
                if (loaded != null) instance = loaded;
            }
            Files.writeString(path, gson.toJson(instance));
        } catch (IOException | RuntimeException e) {
            System.err.println("[speedglitch] Could not read " + path + ": " + e.getMessage());
        }
    }
}
