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

    public double chargeDamagePerSpeed = 40.0; // per block/tick above sprint speed
    public double chargeMaxBonus = 60.0;
    public double ghostStrikeBonus = 10.0;      // extra when you hit as a ghost
    public int ghostDurationTicks = 600;
    public double ghostRange = 96.0;
    public int ghostCooldownTicks = 100;
    public double rubberBandChance = 0.0;       // 0.1 = 10% of ghost hits snap you back

    private static SpearConfig instance = new SpearConfig();

    public static SpearConfig get() {
        return instance;
    }

    /** Returns false, keeping the old settings, if the file cannot be used. */
    public static boolean load() {
        Gson gson = new GsonBuilder().setPrettyPrinting().create();
        Path path = FabricLoader.getInstance().getConfigDir().resolve("speedglitch.json");
        try {
            if (Files.exists(path)) {
                SpearConfig loaded = gson.fromJson(Files.readString(path), SpearConfig.class);
                if (loaded == null || loaded.commandName == null || loaded.itemName == null || loaded.itemId == null) {
                    throw new IllegalArgumentException("the file is empty or a name is null");
                }
                instance = loaded;
            }
            Files.writeString(path, gson.toJson(instance));
            return true;
        } catch (IOException | RuntimeException e) {
            System.err.println("[speedglitch] Could not read " + path + ": " + e.getMessage());
            return false;
        }
    }
}
