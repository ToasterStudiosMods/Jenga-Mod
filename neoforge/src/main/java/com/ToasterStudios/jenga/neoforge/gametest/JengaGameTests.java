package com.ToasterStudios.jenga.neoforge.gametest;

import com.ToasterStudios.jenga.JengaGameRules;
import com.ToasterStudios.jenga.JengaMod;
import com.ToasterStudios.jenga.platform.JengaPlatform;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import com.ToasterStudios.jenga.builder.JengaBuilder;
import net.minecraft.util.math.BlockPos;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTest;
import net.minecraft.test.TestContext;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

import java.nio.file.Files;
import java.util.Deque;

/**
 * Automated smoke tests, run by {@code gradle :neoforge:runGameTestServer}
 * (CI: .github/workflows/test.yml). Dev-only: this package and its structure
 * file are excluded from the release jar.
 */
@GameTestHolder(JengaMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class JengaGameTests {

    /** Loads the mod, checks the gamerule and config, then builds a 3-layer tower. */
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

        // A mock player can't receive Sable's login packets on this test server,
        // so build through the same queue /stack uses. The scripted client test
        // covers the /stack command itself with a real player.
        int before = countJengaPieces(world);
        BlockPos origin = ctx.getAbsolutePos(new BlockPos(0, 1, 0));
        Deque<Runnable> queue = JengaBuilder.createBuildQueue(world, origin, 3);
        for (Runnable piece : queue) piece.run();

        // 3 layers x 3 pieces, each its own Sable sub-level named "jenga".
        ctx.addFinalTask(() -> {
            int made = countJengaPieces(world) - before;
            if (made != 9) {
                ctx.throwGameTestException("expected 9 Jenga pieces for 3 layers, found " + made);
            }
            JengaMod.LOGGER.info("[Jenga Mod] GameTest: 3-layer build made {} Sable pieces", made);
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
