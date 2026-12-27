package com.ToasterStudios.jenga;

import net.minecraft.world.GameRules;

/**
 * The {@code jengaMaxLayers} gamerule. Each loader registers it in its entry
 * point (Fabric through Fabric API, NeoForge through vanilla
 * {@code GameRules.register}) and stores the key here.
 */
public final class JengaGameRules {

    public static final String JENGA_MAX_LAYERS_NAME = "jengaMaxLayers";
    public static final int JENGA_MAX_LAYERS_DEFAULT = 999;

    /** Set by the loader entry point. */
    public static GameRules.Key<GameRules.IntRule> JENGA_MAX_LAYERS;

    private JengaGameRules() {}
}
