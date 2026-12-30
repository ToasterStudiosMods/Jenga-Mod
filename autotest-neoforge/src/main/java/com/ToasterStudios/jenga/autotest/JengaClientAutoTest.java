package com.ToasterStudios.jenga.autotest;

import com.ToasterStudios.jenga.JengaDragHandler;
import com.ToasterStudios.jenga.JengaMod;
import com.ToasterStudios.jenga.client.JengaModClient;
import com.ToasterStudios.jenga.config.JengaConfig;
import dev.ryanhcode.sable.api.sublevel.ServerSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.client.Mouse;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gui.Element;
import net.minecraft.client.gui.ParentElement;
import net.minecraft.client.gui.screen.Screen;
import net.minecraft.client.gui.screen.TitleScreen;
import net.minecraft.client.gui.screen.option.OptionsScreen;
import net.minecraft.client.gui.screen.world.CreateWorldScreen;
import net.minecraft.client.gui.screen.world.WorldCreator;
import net.minecraft.client.gui.widget.PressableWidget;
import net.minecraft.client.option.KeyBinding;
import net.minecraft.client.util.InputUtil;
import net.minecraft.client.util.ScreenshotRecorder;
import net.minecraft.server.integrated.IntegratedServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.Vec3d;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import org.joml.Quaterniond;
import org.joml.Vector3d;
import org.lwjgl.glfw.GLFW;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Scripted play-through of Jenga Mod in a real NeoForge client. Lives in its
 * own test-only mod (jengamod_autotest), which CI loads next to the release
 * jar; it is never part of Jenga Mod itself.
 *
 * <p>It creates a superflat world with cheats on, then drives the game through the
 * real input paths: chat commands, the mouse button handler (which also fires
 * MouseRightHoldMixin), the mouse wheel handler (hotbar slot packet → ScrollMixin),
 * the distance-modifier keybind, and the Options screen button. After each
 * step it reads the integrated server's Sable state and logs
 * "JENGA-AUTOTEST PASS|FAIL|INFO ...".
 */
@EventBusSubscriber(modid = "jengamod_autotest", value = Dist.CLIENT)
public final class JengaClientAutoTest {

    private static final boolean ENABLED = !"false".equals(System.getProperty("jengamod.autotest"));
    /** -Djengamod.autotest.lastStep=22 stops after the drag checks. */
    private static final int LAST_STEP = Integer.getInteger("jengamod.autotest.lastStep", Integer.MAX_VALUE);
    private static final int MAX_TICKS = 20 * 60 * 10;

    private static int step = 0;
    private static int wait = 0;
    private static int ticks = 0;
    private static int pass = 0;
    private static int fail = 0;
    private static boolean done = false;

    // Shared state between steps
    private static double towerCx, towerCz, towerMinY, towerMaxY, towerMinX, towerFaceX;
    private static UUID grabbedId;
    private static Quaterniond orientBefore;
    private static double distBefore;

    private record Piece(UUID id, Vector3d pos, Quaterniond rot) {}

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (!ENABLED || done) return;
        MinecraftClient mc = MinecraftClient.getInstance();
        if (mc.getOverlay() != null) return; // still loading resources
        if (++ticks > MAX_TICKS) {
            fail("timeout", "stopped at step " + step);
            finish(mc);
            return;
        }
        if (mc.world != null) {
            mc.options.pauseOnLostFocus = false;
        }
        if (wait > 0) { wait--; return; }
        try {
            runStep(mc);
        } catch (Throwable t) {
            JengaMod.LOGGER.error("JENGA-AUTOTEST step {} threw", step, t);
            fail("step-" + step, t.toString());
            step++;
            wait = 20;
        }
    }

    // ── Drag lag measurement: turn the camera a little every frame, like a real
    //    mouse, and compare where the piece is drawn with where the player looks. ──

    private static final double SWEEP_DEG_PER_SECOND = 90.0;
    /** How far to turn before turning back. */
    private static double sweepTurnDegrees = 60.0;
    private static Vec3d pushStart = Vec3d.ZERO;
    private static double pushed;
    private static boolean sweeping = false;
    private static long sweepLastNanos;
    private static double sweepSeconds, sweepSum, sweepMax;
    private static int sweepFrames;
    private static Vector3d lastDrawn;
    private static double biggestJump;

    @SubscribeEvent
    public static void onFrameStart(RenderFrameEvent.Pre event) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!sweeping || mc.player == null) return;
        long now = System.nanoTime();
        double dt = sweepLastNanos == 0 ? 0 : (now - sweepLastNanos) / 1.0e9;
        sweepLastNanos = now;
        sweepSeconds += dt;
        // By default back and forth between 30 degrees left and right of the tower
        // direction, so the long ends of the piece never reach the player.
        double dir = (int) (sweepSeconds * SWEEP_DEG_PER_SECOND / sweepTurnDegrees) % 2 == 0 ? 1 : -1;
        float yaw = (float) (mc.player.getYaw() + dir * SWEEP_DEG_PER_SECOND * dt);
        mc.player.setYaw(yaw);
        mc.player.prevYaw = yaw; // what vanilla's mouse handling does
    }

    @SubscribeEvent
    public static void onFrameEnd(RenderFrameEvent.Post event) {
        MinecraftClient mc = MinecraftClient.getInstance();
        if (!sweeping || mc.player == null || mc.world == null) return;
        var container = SubLevelContainer.getContainer(mc.world);
        if (container != null && container.getSubLevel(grabbedId) instanceof ClientSubLevel piece) {
            float tickDelta = event.getPartialTick().getTickDelta(true);
            Vector3d drawn = new Vector3d(piece.renderPose().position());
            if (lastDrawn != null) biggestJump = Math.max(biggestJump, drawn.distance(lastDrawn));
            lastDrawn = drawn;
            double off = distToRay(drawn,
                mc.gameRenderer.getCamera().getPos(), mc.player.getRotationVec(tickDelta));
            sweepFrames++;
            sweepSum += off;
            sweepMax = Math.max(sweepMax, off);
        }
        pushed = Math.max(pushed, mc.player.getPos().distanceTo(pushStart));
        if (sweepSeconds >= Math.max(2.0, sweepTurnDegrees / SWEEP_DEG_PER_SECOND)) sweeping = false;
    }

    private static void runStep(MinecraftClient mc) throws Exception {
        if (step > LAST_STEP && step < 100) { finish(mc); return; }
        switch (step) {
            case 0 -> { // Open "Create New World"
                info("opening Create World screen");
                CreateWorldScreen.create(mc, new TitleScreen());
                step++; wait = 20;
            }
            case 1 -> { // Superflat with cheats on, then create it
                if (!(mc.currentScreen instanceof CreateWorldScreen cws)) { wait = 10; return; }
                WorldCreator wc = cws.getWorldCreator();
                wc.setWorldName("JengaAutoTest");
                wc.setCheatsEnabled(true);
                for (WorldCreator.WorldType type : wc.getNormalWorldTypes()) {
                    if (type.getName().getString().toLowerCase().contains("flat")) { wc.setWorldType(type); break; }
                }
                if (!pressButton(cws, "Create New World")) { fail("create-world", "button not found"); finish(mc); return; }
                step++; wait = 20;
            }
            case 2 -> { // Wait until in the world
                if (mc.world == null || mc.player == null || mc.getServer() == null) { wait = 20; return; }
                if (mc.currentScreen != null) mc.setScreen(null);
                pass("world", "joined singleplayer world");
                step++; wait = 100;
            }
            case 3 -> { // Build a 6-layer tower away from the player
                command(mc, "time set day");
                command(mc, "difficulty peaceful"); // superflat slimes would knock the player around
                command(mc, "tp @s 0.5 -60 0.5");
                step++; wait = 20;
            }
            case 4 -> {
                command(mc, "stack 6");
                step++; wait = 60;
            }
            case 5 -> { // 18 Sable pieces?
                List<Piece> ps = pieces(mc);
                if (ps.size() == 18) pass("stack", "/stack 6 built 18 Sable pieces");
                else fail("stack", "/stack 6 built " + ps.size() + " pieces, expected 18");
                if (ps.isEmpty()) { finish(mc); return; }
                towerMinY = ps.stream().mapToDouble(p -> p.pos.y).min().orElse(0);
                towerMaxY = ps.stream().mapToDouble(p -> p.pos.y).max().orElse(0);
                towerMinX = ps.stream().mapToDouble(p -> p.pos.x).min().orElse(0);
                towerCx = ps.stream().mapToDouble(p -> p.pos.x).average().orElse(0);
                towerCz = ps.stream().mapToDouble(p -> p.pos.z).average().orElse(0);
                info(String.format("tower x=%.1f..center %.1f, z center %.1f, y %.1f..%.1f", towerMinX, towerCx, towerCz, towerMinY, towerMaxY));
                // Stand 3 blocks west of the tower's west face (inside survival reach), facing east.
                towerFaceX = towerMinX - 1.5;
                command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f -90 0", towerFaceX - 3.0, towerMinY + 0.5, towerCz));
                step++; wait = 40;
            }
            case 6 -> { // Top-3 protection: try to grab a top-layer piece
                lookAt(mc, new Vec3d(towerFaceX + 0.05, towerMaxY, towerCz)); // top layer
                step++; wait = 5;
            }
            case 7 -> {
                info("crosshair before top click: " + describeCrosshair(mc));
                click(mc, true); click(mc, false);
                step++; wait = 10;
            }
            case 8 -> {
                if (!JengaDragHandler.isGrabbing(mc.player.getUuid())) pass("top-protection", "top-layer piece could not be grabbed");
                else { fail("top-protection", "grabbed a top-layer piece"); click(mc, true); click(mc, false); }
                screenshot(mc, "01-tower");
                step++; wait = 10;
            }
            case 9 -> { // Grab a bottom-layer piece
                lookAt(mc, new Vec3d(towerFaceX + 0.05, towerMinY + 1.0, towerCz)); // layer 2 of 6
                step++; wait = 5;
            }
            case 10 -> {
                info("crosshair before bottom click: " + describeCrosshair(mc));
                // Remember the piece under the crosshair, to follow it.
                grabbedId = mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult hit
                    && dev.ryanhcode.sable.Sable.HELPER.getContaining(mc.world, hit.getBlockPos()) instanceof ClientSubLevel target
                    ? target.getUniqueId() : null;
                click(mc, true); click(mc, false);
                step++; wait = 10;
            }
            case 11 -> {
                if (JengaDragHandler.isGrabbing(mc.player.getUuid())) pass("grab", "bottom-layer piece grabbed with right-click");
                else fail("grab", "right-click on a bottom piece did not grab it");
                step++; wait = 30;
            }
            case 12 -> { // Carry the piece into the open, so nothing gets in its way
                command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f -90 0", towerFaceX - 20.0, towerMinY + 0.5, towerCz));
                step = 101; wait = 20;
            }
            case 101 -> { // Drag: look 30 degrees to the left and check the piece follows
                mc.player.setYaw(mc.player.getYaw() - 30.0F);
                step = 13; wait = 30;
            }
            case 13 -> {
                Piece p = find(mc, grabbedId);
                if (p == null) { fail("drag", "grabbed piece not found"); step++; return; }
                double off = distToRay(p.pos, mc.player.getEyePos(), mc.player.getRotationVector());
                if (off < 1.5) pass("drag", String.format("piece followed the camera (%.2f blocks off the look line)", off));
                else fail("drag", String.format("piece is %.2f blocks off the look line", off));
                orientBefore = p.rot;
                distBefore = p.pos.distance(toJoml(mc.player.getEyePos()));
                screenshot(mc, "02-dragging");
                sweepFrames = 0; sweepSum = 0; sweepMax = 0; sweepLastNanos = 0;
                sweepSeconds = 0; sweeping = true;
                step = 100; wait = 5;
            }
            case 100 -> { // Drag lag: the camera is turning (see onFrame), is the drawn piece keeping up?
                if (sweeping) { wait = 5; return; }
                double avg = sweepFrames == 0 ? Double.NaN : sweepSum / sweepFrames;
                String result = String.format("while turning %.0f deg/s the drawn piece was off the crosshair by avg %.3f, max %.3f blocks over %d frames",
                    SWEEP_DEG_PER_SECOND, avg, sweepMax, sweepFrames);
                if (sweepFrames > 20 && sweepMax < 0.05) pass("drag-lag", result);
                else fail("drag-lag", result);
                // Now a full circle, which swings the long ends of the piece through the player.
                sweepLastNanos = 0; sweepSeconds = 0; pushed = 0; pushStart = mc.player.getPos();
                sweepTurnDegrees = 360.0; sweeping = true;
                step = 104; wait = 5;
            }
            case 104 -> { // The held piece must not move the player holding it
                if (sweeping) { wait = 5; return; }
                sweepTurnDegrees = 60.0;
                String push = String.format("the held piece moved its holder %.3f blocks during a full turn", pushed);
                if (pushed < 0.05) pass("no-fling", push);
                else fail("no-fling", push);
                step = 14; wait = 20;
            }
            case 14 -> { scroll(mc, -1.0); step++; wait = 15; }
            case 15 -> {
                Piece p = find(mc, grabbedId);
                double a = p == null ? -1 : angleDeg(orientBefore, p.rot);
                info(String.format("rotation after 1st scroll: %.1f deg", a));
                if (a > 45) { pass("rotate", String.format("scroll turned the piece %.0f deg", a)); step += 3; }
                else step++;
            }
            case 16 -> { scroll(mc, -1.0); step++; wait = 15; }
            case 17 -> {
                Piece p = find(mc, grabbedId);
                double a = p == null ? -1 : angleDeg(orientBefore, p.rot);
                if (a > 45) pass("rotate", String.format("scroll turned the piece %.0f deg (the first scroll of a grab only primes the slot tracker, same as on Fabric)", a));
                else fail("rotate", String.format("piece turned %.1f deg after two scrolls", a));
                step++;
            }
            case 18 -> { // Distance: hold the modifier key and scroll
                Piece p = find(mc, grabbedId);
                if (p != null) distBefore = p.pos.distance(toJoml(mc.player.getEyePos()));
                JengaModClient.distanceModifierKey.setPressed(true);
                step++; wait = 5;
            }
            case 19 -> { scroll(mc, -1.0); step++; wait = 15; }
            case 20 -> {
                JengaModClient.distanceModifierKey.setPressed(false);
                Piece p = find(mc, grabbedId);
                double d = p == null ? -1 : p.pos.distance(toJoml(mc.player.getEyePos()));
                double delta = d - distBefore;
                if (Math.abs(delta) > 0.5) pass("distance", String.format("modifier+scroll changed drag distance by %.2f blocks", delta));
                else fail("distance", String.format("drag distance changed by %.2f blocks", delta));
                step++; wait = 5;
            }
            case 21 -> { // Start turning again, so the release happens mid-motion
                sweepFrames = 0; sweepSum = 0; sweepMax = 0; sweepLastNanos = 0; sweepSeconds = 0;
                lastDrawn = null; biggestJump = 0; sweeping = true;
                step = 103; wait = 5;
            }
            case 103 -> { // Release with a second right-click (lazy drag mode)
                click(mc, true); click(mc, false);
                step = 22; wait = 10;
            }
            case 22 -> {
                if (!JengaDragHandler.isGrabbing(mc.player.getUuid())) pass("release", "second right-click released the piece");
                else fail("release", "piece still grabbed after second right-click");
                // Turning moves the piece under 0.1 blocks per frame at 120 fps; a snap would be a block or more.
                String jump = String.format("biggest move between two frames was %.3f blocks over %d frames", biggestJump, sweepFrames);
                if (sweepFrames > 20 && biggestJump < 0.4) pass("release-smooth", jump);
                else fail("release-smooth", jump);
                step++; wait = 160; // let the placement validator settle and report in chat
            }
            case 23 -> { // Hold-to-drag mode: press, hold, release the mouse button
                command(mc, String.format(java.util.Locale.ROOT, "tp @s %.2f %.2f %.2f -90 0", towerFaceX - 3.0, towerMinY + 0.5, towerCz));
                step = 102; wait = 20;
            }
            case 102 -> {
                JengaConfig.setLazyDragEnabled(false);
                lookAt(mc, new Vec3d(towerFaceX + 0.05, towerMinY + 2.0, towerCz)); // layer 3 of 6
                step = 24; wait = 10;
            }
            case 24 -> {
                info("crosshair before hold click: " + describeCrosshair(mc));
                click(mc, true);
                step++; wait = 20;
            }
            case 25 -> {
                boolean held = JengaDragHandler.isGrabbing(mc.player.getUuid());
                if (held) pass("hold-grab", "holding right-click grabbed a piece");
                else fail("hold-grab", "holding right-click did not grab a piece");
                click(mc, false);
                step++; wait = 10;
            }
            case 26 -> {
                if (!JengaDragHandler.isGrabbing(mc.player.getUuid())) pass("hold-release", "letting go of right-click released the piece (MouseRightHoldMixin + packet)");
                else fail("hold-release", "piece still grabbed after letting go");
                JengaConfig.setLazyDragEnabled(true);
                step++; wait = 10;
            }
            case 27 -> { // Options -> Jenga Config
                mc.setScreen(new OptionsScreen(null, mc.options));
                step++; wait = 10;
            }
            case 28 -> {
                if (pressButton(mc.currentScreen, "Jenga Config")) step++;
                else { fail("config-button", "no Jenga Config button on the Options screen"); step = 31; }
                wait = 10;
            }
            case 29 -> {
                String name = mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName();
                if (name.equals("JengaSettingsScreen")) pass("config-screen", "Options > Jenga Config opened the settings screen");
                else fail("config-screen", "screen after button is " + name);
                screenshot(mc, "03-jenga-settings");
                if (pressButton(mc.currentScreen, "Jenga Blocks")) step++;
                else { info("no Jenga Blocks button found on the settings screen"); step = 31; }
                wait = 10;
            }
            case 30 -> {
                String name = mc.currentScreen == null ? "none" : mc.currentScreen.getClass().getSimpleName();
                if (name.equals("JengaBlocksScreen")) pass("blocks-screen", "Jenga Blocks screen opened");
                else fail("blocks-screen", "screen after button is " + name);
                screenshot(mc, "04-jenga-blocks");
                step++; wait = 10;
            }
            case 31 -> { // Fall detection: remove the ground under the tower so it drops
                mc.setScreen(null);
                info("pieces before removing the ground: " + pieces(mc).size());
                command(mc, String.format(java.util.Locale.ROOT, "fill %d -64 %d %d -61 %d air",
                    (int) Math.floor(towerCx - 7), (int) Math.floor(towerCz - 7), (int) Math.ceil(towerCx + 7), (int) Math.ceil(towerCz + 7)));
                step++; wait = 200;
            }
            case 32 -> {
                List<Piece> ps = pieces(mc);
                double top = ps.stream().mapToDouble(p -> p.pos.y).max().orElse(Double.NaN);
                info(String.format("after removing the ground: %d pieces, top y %.2f (was %.2f)", ps.size(), top, towerMaxY));
                screenshot(mc, "05-tower-fell");
                step++; wait = 10;
            }
            default -> finish(mc);
        }
    }

    // ── helpers ──────────────────────────────────────────────────────────

    private static void finish(MinecraftClient mc) {
        if (done) return;
        done = true;
        JengaMod.LOGGER.info("JENGA-AUTOTEST SUMMARY pass={} fail={}", pass, fail);
        mc.scheduleStop();
    }

    private static void pass(String name, String msg) { pass++; JengaMod.LOGGER.info("JENGA-AUTOTEST PASS {}: {}", name, msg); }
    private static void fail(String name, String msg) { fail++; JengaMod.LOGGER.error("JENGA-AUTOTEST FAIL {}: {}", name, msg); }
    private static void info(String msg) { JengaMod.LOGGER.info("JENGA-AUTOTEST INFO {}", msg); }

    private static void command(MinecraftClient mc, String cmd) {
        info("/" + cmd);
        mc.player.networkHandler.sendChatCommand(cmd);
    }

    private static void lookAt(MinecraftClient mc, Vec3d target) {
        Vec3d eye = mc.player.getEyePos();
        double dx = target.x - eye.x, dy = target.y - eye.y, dz = target.z - eye.z;
        double h = Math.sqrt(dx * dx + dz * dz);
        float yaw = (float) (Math.toDegrees(Math.atan2(dz, dx)) - 90.0);
        float pitch = (float) -Math.toDegrees(Math.atan2(dy, h));
        mc.player.setYaw(yaw);
        mc.player.setPitch(pitch);
        mc.player.prevYaw = yaw;
        mc.player.prevPitch = pitch;
    }

    /** Real mouse-button path (fires MouseRightHoldMixin). Falls back to the keybind if the window ignored it. */
    private static void click(MinecraftClient mc, boolean press) throws Exception {
        long window = mc.getWindow().getHandle();
        Method m = mouseMethod(new String[] {"onMouseButton", "onPress"}, long.class, int.class, int.class, int.class);
        m.invoke(mc.mouse, window, GLFW.GLFW_MOUSE_BUTTON_RIGHT, press ? GLFW.GLFW_PRESS : GLFW.GLFW_RELEASE, 0);
        // Only if the handler ignored the click: pressing twice would grab and release at once.
        if (mc.options.useKey.isPressed() != press) {
            InputUtil.Key key = InputUtil.Type.MOUSE.createFromCode(GLFW.GLFW_MOUSE_BUTTON_RIGHT);
            KeyBinding.setKeyPressed(key, press);
            if (press) KeyBinding.onKeyPressed(key);
        }
    }

    /** Real mouse-wheel path: changes the hotbar slot, which the server's ScrollMixin turns into rotation/distance. */
    private static void scroll(MinecraftClient mc, double amount) throws Exception {
        int slotBefore = mc.player.getInventory().selectedSlot;
        long window = mc.getWindow().getHandle();
        Method m = mouseMethod(new String[] {"onMouseScroll", "onScroll"}, long.class, double.class, double.class);
        m.invoke(mc.mouse, window, 0.0, amount);
        info("scroll: hotbar slot " + slotBefore + " -> " + mc.player.getInventory().selectedSlot);
    }

    /** Looks the Mouse handler up by its Yarn name (dev) or Mojang name (release game). */
    private static Method mouseMethod(String[] names, Class<?>... params) throws NoSuchMethodException {
        for (String n : names) {
            try {
                Method m = Mouse.class.getDeclaredMethod(n, params);
                m.setAccessible(true);
                return m;
            } catch (NoSuchMethodException ignored) {
            }
        }
        throw new NoSuchMethodException("Mouse." + String.join("/", names));
    }

    private static boolean pressButton(Screen screen, String label) {
        if (screen == null) return false;
        List<PressableWidget> found = new ArrayList<>();
        collect(screen, found);
        for (PressableWidget w : found) {
            if (w.getMessage().getString().contains(label)) {
                info("pressing button '" + w.getMessage().getString() + "' on " + screen.getClass().getSimpleName());
                w.onPress();
                return true;
            }
        }
        List<String> labels = new ArrayList<>();
        for (PressableWidget w : found) labels.add(w.getMessage().getString());
        info("buttons on " + screen.getClass().getSimpleName() + ": " + labels);
        return false;
    }

    private static void collect(ParentElement parent, List<PressableWidget> out) {
        for (Element e : parent.children()) {
            if (e instanceof PressableWidget w) out.add(w);
            if (e instanceof ParentElement p) collect(p, out);
        }
    }

    private static void screenshot(MinecraftClient mc, String name) {
        ScreenshotRecorder.saveScreenshot(mc.runDirectory, "jenga-" + name + ".png", mc.getFramebuffer(), t -> info("screenshot " + name + ": " + t.getString()));
    }

    private static List<Piece> pieces(MinecraftClient mc) throws Exception {
        IntegratedServer server = mc.getServer();
        if (server == null) return List.of();
        return server.submit(() -> {
            List<Piece> out = new ArrayList<>();
            ServerWorld world = server.getOverworld();
            ServerSubLevelContainer c = SubLevelContainer.getContainer(world);
            if (c == null) return out;
            for (ServerSubLevel sl : c.getAllSubLevels()) {
                if (!"jenga".equals(sl.getName())) continue;
                out.add(new Piece(sl.getUniqueId(), new Vector3d(sl.logicalPose().position()), new Quaterniond(sl.logicalPose().orientation())));
            }
            return out;
        }).get(10, TimeUnit.SECONDS);
    }

    /** What the crosshair is on, and whether the server sees a Sable piece there. */
    private static String describeCrosshair(MinecraftClient mc) throws Exception {
        if (!(mc.crosshairTarget instanceof net.minecraft.util.hit.BlockHitResult bhr)) {
            return String.valueOf(mc.crosshairTarget == null ? "nothing" : mc.crosshairTarget.getType());
        }
        net.minecraft.util.math.BlockPos pos = bhr.getBlockPos();
        IntegratedServer server = mc.getServer();
        String onServer = server == null ? "?" : String.valueOf(server.submit(() ->
            dev.ryanhcode.sable.Sable.HELPER.getContaining(server.getOverworld(), pos) != null).get(10, TimeUnit.SECONDS));
        return "block " + bhr.getType() + " at " + pos.toShortString() + " side " + bhr.getSide()
            + " state " + mc.world.getBlockState(pos) + ", Sable piece there: " + onServer
            + ", cursor locked: " + mc.mouse.isCursorLocked();
    }

    private static Piece find(MinecraftClient mc, UUID id) throws Exception {
        if (id == null) return null;
        for (Piece p : pieces(mc)) if (p.id.equals(id)) return p;
        return null;
    }

    private static Vector3d toJoml(Vec3d v) { return new Vector3d(v.x, v.y, v.z); }

    private static double distToRay(Vector3d p, Vec3d origin, Vec3d dir) {
        Vector3d o = toJoml(origin);
        Vector3d d = new Vector3d(dir.x, dir.y, dir.z).normalize();
        Vector3d op = new Vector3d(p).sub(o);
        double t = Math.max(0, op.dot(d));
        return new Vector3d(o).fma(t, d).distance(p);
    }

    private static double angleDeg(Quaterniond a, Quaterniond b) {
        double dot = Math.abs(a.x * b.x + a.y * b.y + a.z * b.z + a.w * b.w);
        return Math.toDegrees(2.0 * Math.acos(Math.min(1.0, dot)));
    }

    private JengaClientAutoTest() {}
}
