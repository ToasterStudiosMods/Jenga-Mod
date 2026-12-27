package com.ToasterStudios.jenga.neoforge.gametest;

import com.ToasterStudios.jenga.JengaGameRules;
import com.ToasterStudios.jenga.JengaMod;
import com.ToasterStudios.jenga.platform.JengaPlatform;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.minecraft.util.math.Vec3d;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;

/**
 * Automated smoke tests, run by {@code gradle :neoforge:runGameTestServer}
 * (CI: .github/workflows/test.yml). Dev-only: this package and its structure
 * file are excluded from the release jar.
 */
@GameTestHolder(JengaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JengaGameTests {

    /** Loads the mod, checks the gamerule and config, then runs /stack 3 as a player. */
    @GameTest(templateName = "gametest_empty", tickLimit = 200)
    public static void stackBuildsTower(TestContext ctx) {
        ServerWorld world = ctx.getWorld();

        int maxLayers = world.getGameRules().getInt(JengaGameRules.JENGA_MAX_LAYERS);
        if (maxLayers != JengaGameRules.JENGA_MAX_LAYERS_DEFAULT) {
            ctx.throwGameTestException("jengaMaxLayers gamerule is " + maxLayers + ", expected " + JengaGameRules.JENGA_MAX_LAYERS_DEFAULT);
        }

        if (!Files.exists(JengaPlatform.get().configDir().resolve("jengamod.json"))) {
            ctx.throwGameTestException("config/jengamod.json was not written");
        }

        ServerPlayerEntity player = ctx.createMockCreativeServerPlayerInWorld();
        Vec3d pos = ctx.getAbsolute(new Vec3d(0.5, 2.0, 0.5));
        player.refreshPositionAndAngles(pos.x, pos.y, pos.z, 0.0F, 0.0F);

        int before = countJengaPieces(world);
        world.getServer().getCommandManager().executeWithPrefix(player.getCommandSource(), "stack 3");

        // 3 layers x 3 pieces, each its own Sable sub-level named "jenga".
        ctx.addFinalTask(() -> {
            int made = countJengaPieces(world) - before;
            if (made != 9) {
                ctx.throwGameTestException("expected 9 Jenga pieces after /stack 3, found " + made);
            }
            JengaMod.LOGGER.info("[Jenga Mod] GameTest: /stack 3 built {} Sable pieces", made);
        });
    }

    private static int countJengaPieces(ServerWorld world) {
        ServerSubLevelContainer container = SubLevelContainer.getContainer(world);
        if (container == null) return 0;
        int n = 0;
        for (ServerSubLevel sl : container.getAllSubLevels()) {
            if ("jenga".equals(sl.getName())) n++;
        }
        return n;
    }

    private JengaGameTests() {}
}
