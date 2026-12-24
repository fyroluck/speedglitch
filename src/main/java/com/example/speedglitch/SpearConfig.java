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

    public double strikeDamage = 16.0;       // 16 = 8 hearts, before speed bonus
    public double strikeRange = 6.0;         // how close the ghost's aim must be
    public int ghostMaxTicks = 200;          // then you snap back to your body
    public double ghostMaxDistance = 40.0;
    public int cooldownTicks = 100;
    public double rubberBandChance = 0.0;    // 0.1 = 10% of strikes fail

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
