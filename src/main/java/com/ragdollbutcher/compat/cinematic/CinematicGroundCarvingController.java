package com.ragdollbutcher.compat.cinematic;

import com.ragdollbutcher.RagdollButcher;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.client.RagdollifiedClientBridge;
import com.ragdollbutcher.compat.CompatLoader;
import com.ragdollbutcher.config.RagdollButcherConfig;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import com.ragdollbutcher.network.StationCarvePayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHandEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import org.joml.Matrix4f;
import org.joml.Vector4f;

import javax.annotation.Nullable;
import java.util.Random;

/**
 * Built-in client-side Cinematic Camera + Two-Handed 3D Arm/Knife controller supporting Ground Corpse field dressing,
 * and seamlessly handling Modular Butcher Table &amp; Meat Hook stations on Cinematic Interactions &lt; 0.18.12.
 * Zero {@code dev.dyslexic.cinematic} imports so classloading stays strictly optional.
 */
@EventBusSubscriber(modid = RagdollButcher.MOD_ID, value = Dist.CLIENT)
public final class CinematicGroundCarvingController {
    private static final double INTRO_DURATION_SEC = 0.28;
    private static final double OUTRO_DURATION_SEC = 0.22;
    private static final double CHOP_DOWN_SEC = 0.055;
    private static final double CHOP_UP_SEC = 0.145;
    private static final double CHOP_TOTAL_SEC = CHOP_DOWN_SEC + CHOP_UP_SEC;
    private static final long CLICK_DEBOUNCE_MS = 140L;
    private static final int FINISH_EXIT_TICKS = 5;

    private static final int MARK_BASE_COLOR = 0xF2FFF4CC;
    private static final int MARK_HOVER_COLOR = 0xFFFFFFFF;

    private static final Matrix4f VIEW_PROJ = new Matrix4f();
    private static final Matrix4f INVERSE_VIEW_PROJ = new Matrix4f();
    private static final Random RANDOM = new Random();

    private enum Phase {
        NONE,
        ACTIVE,
        OUTRO
    }

    private enum Mode {
        GROUND,
        TABLE,
        HOOK
    }

    private static Phase phase = Phase.NONE;
    private static Mode mode = Mode.GROUND;
    private static int activeCorpseId = -1;
    private static double phaseStartSec;
    private static double chopStartSec = -10.0;
    private static double lastRenderSec = -1.0;
    private static long lastClickMs;
    private static int finishCountdownTicks = -1;
    private static int lastBloodColor = 0x9E1B1B;

    private static Vec3 stationAnchor = Vec3.ZERO;
    private static Vec3 approachDir = new Vec3(0.0, 0.0, 1.0);
    private static Vec3 approachRight = new Vec3(-1.0, 0.0, 0.0);
    private static float leanYawDeg;
    private static float leanPitchDeg = 44.0f;

    private static Vec3 outroStartCamPos = Vec3.ZERO;
    private static float outroStartYaw;
    private static float outroStartPitch;
    private static Vec3 lastCamPos = Vec3.ZERO;
    private static float lastCamYaw;
    private static float lastCamPitch;

    private static boolean hasValidMatrices;
    private static Vec3 cutCenter = Vec3.ZERO;
    private static Vec3 cutDir = new Vec3(1.0, 0.0, 0.0);
    private static Vec3 cutPlaneNormal = new Vec3(0.0, 1.0, 0.0);
    private static float lineHalfLen = 0.30f;
    private static float knifeScale = 0.42f;
    private static SizeTier sizeTier = SizeTier.MEDIUM;

    private static Vec3 targetRightHand = Vec3.ZERO;
    private static Vec3 smoothRightHand = Vec3.ZERO;
    private static Vec3 smoothLeftHand = Vec3.ZERO;
    private static boolean handsInitialized;
    private static boolean overMark;

    private CinematicGroundCarvingController() {}

    public static boolean isActive() {
        return phase != Phase.NONE;
    }

    public static boolean begin(CorpseEntity corpse) {
        if (!CompatLoader.useCinematicCarving() || !RagdollButcherConfig.ENABLE_CINEMATIC_GROUND_BUTCHERING.get()) {
            return false;
        }
        return startSession(corpse, Mode.GROUND, resolveTorsoPos(corpse), 44.0f);
    }

    public static boolean beginTable(CorpseEntity corpse, Vec3 hitPos) {
        if (!CompatLoader.useCinematicCarving()) {
            return false;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null) {
            return false;
        }
        BlockPos basePos = corpse.getStationPos().orElseGet(corpse::blockPosition);
        BlockPos tilePos = basePos;
        if (mc.level.getBlockEntity(basePos) instanceof ButcherTableBlockEntity tableBe) {
            tilePos = tableBe.findNearestOccupiedTile(mc.level, hitPos);
        }
        Vec3 anchor = Vec3.atCenterOf(tilePos).add(0.0, 0.5, 0.0);
        return startSession(corpse, Mode.TABLE, anchor, 42.0f);
    }

    public static boolean beginHook(CorpseEntity corpse) {
        if (!CompatLoader.useCinematicCarving()) {
            return false;
        }
        BlockPos hookPos = corpse.getStationPos().orElseGet(corpse::blockPosition);
        Vec3 anchor = Vec3.atCenterOf(hookPos).add(0.0, -0.56, 0.0);
        return startSession(corpse, Mode.HOOK, anchor, 14.0f);
    }

    private static boolean startSession(CorpseEntity corpse, Mode targetMode, Vec3 anchor, float pitchDeg) {
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        CorpseState requiredState = expectedStateFor(targetMode);
        if (player == null || mc.level == null || corpse.isRemoved()
                || corpse.getCorpseState() != requiredState || corpse.getRemainingSteps() <= 0) {
            return false;
        }
        if (mc.screen != null || player.isSpectator() || player.isPassenger()) {
            return false;
        }

        Vec3 horizToTarget = new Vec3(anchor.x - player.getX(), 0.0, anchor.z - player.getZ());
        if (horizToTarget.lengthSqr() < 0.02) {
            float rad = player.getYRot() * Mth.DEG_TO_RAD;
            horizToTarget = new Vec3(-Mth.sin(rad), 0.0, Mth.cos(rad));
        }

        mode = targetMode;
        stationAnchor = anchor;
        Vec3 initialApproach = CinematicCarvingRenderer.safeNormalize(horizToTarget, new Vec3(0.0, 0.0, 1.0));
        approachDir = initialApproach;
        approachRight = CinematicCarvingRenderer.safeNormalize(
                approachDir.cross(new Vec3(0.0, 1.0, 0.0)), new Vec3(1.0, 0.0, 0.0));
        leanYawDeg = (float) (Mth.atan2(-approachDir.x, approachDir.z) * Mth.RAD_TO_DEG);
        leanPitchDeg = pitchDeg;

        activeCorpseId = corpse.getId();
        phase = Phase.ACTIVE;
        phaseStartSec = nowSeconds();
        chopStartSec = -10.0;
        lastRenderSec = -1.0;
        finishCountdownTicks = -1;
        handsInitialized = false;
        hasValidMatrices = false;
        overMark = false;
        syncGeometry(corpse);

        approachDir = chooseClearApproachDir(player, corpse, targetMode, initialApproach);
        approachRight = CinematicCarvingRenderer.safeNormalize(
                approachDir.cross(new Vec3(0.0, 1.0, 0.0)), new Vec3(1.0, 0.0, 0.0));
        syncGeometry(corpse);

        Vec3 desiredCam = computeDesiredCameraPos(cutCenter, approachDir, targetMode, sizeTier);
        Vec3 clearCam = resolveUnobstructedCamPos(player, cutCenter, desiredCam);
        leanYawDeg = computeLookYaw(clearCam, cutCenter);
        leanPitchDeg = computeLookPitch(clearCam, cutCenter);

        smoothRightHand = cutCenter.add(cutPlaneNormal.scale(0.18));
        targetRightHand = smoothRightHand;
        smoothLeftHand = computeLeftHoldPoint();

        mc.setScreen(new CinematicGroundCarvingScreen());
        return true;
    }

    static void beginOutro() {
        if (phase != Phase.ACTIVE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CinematicGroundCarvingScreen) {
            mc.setScreen(null);
        }
        outroStartCamPos = lastCamPos;
        outroStartYaw = lastCamYaw;
        outroStartPitch = lastCamPitch;
        phase = Phase.OUTRO;
        phaseStartSec = nowSeconds();
    }

    private static void stopImmediately() {
        phase = Phase.NONE;
        activeCorpseId = -1;
        finishCountdownTicks = -1;
        handsInitialized = false;
        hasValidMatrices = false;
        overMark = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.screen instanceof CinematicGroundCarvingScreen) {
            mc.setScreen(null);
        }
    }

    @Nullable
    static CorpseEntity getActiveCorpse() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || activeCorpseId < 0) {
            return null;
        }
        if (mc.level.getEntity(activeCorpseId) instanceof CorpseEntity corpse && !corpse.isRemoved()) {
            return corpse;
        }
        return null;
    }

    static void handleMouseClick(int button) {
        if (phase != Phase.ACTIVE || (button != 0 && button != 1) || finishCountdownTicks >= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        CorpseEntity corpse = getActiveCorpse();
        if (player == null || corpse == null || corpse.getRemainingSteps() <= 0) {
            return;
        }
        ItemStack knife = player.getMainHandItem();
        if (!corpse.canBeCarvedWith(knife)) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - lastClickMs < CLICK_DEBOUNCE_MS) {
            return;
        }
        lastClickMs = nowMs;

        // Project right hand back onto the cut plane along surface normal.
        double distFromPlane = smoothRightHand.subtract(cutCenter).dot(cutPlaneNormal);
        Vec3 hitWorld = smoothRightHand.subtract(cutPlaneNormal.scale(distFromPlane));
        lastBloodColor = corpse.resolveBloodColor();
        chopStartSec = nowSeconds();

        PacketDistributor.sendToServer(new StationCarvePayload(
                corpse.getId(), hitWorld.x, hitWorld.y, hitWorld.z));

        int cutIndex = Math.max(0, corpse.getMaxSteps() - corpse.getRemainingSteps());
        player.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.45f, 1.12f + (cutIndex % 3) * 0.08f);
        spawnBloodParticles(mc, hitWorld);
    }

    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        if (phase == Phase.NONE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null || player.isSpectator() || player.isPassenger()) {
            stopImmediately();
            return;
        }
        if (player.hurtTime > 0) {
            stopImmediately();
            return;
        }
        if (phase == Phase.OUTRO) {
            if (nowSeconds() - phaseStartSec >= OUTRO_DURATION_SEC) {
                stopImmediately();
            }
            return;
        }

        if (!(mc.screen instanceof CinematicGroundCarvingScreen)) {
            beginOutro();
            return;
        }
        if (finishCountdownTicks > 0) {
            finishCountdownTicks--;
            return;
        }
        if (finishCountdownTicks == 0) {
            beginOutro();
            return;
        }

        CorpseEntity corpse = getActiveCorpse();
        ItemStack knife = player.getMainHandItem();
        CorpseState expectedState = expectedStateFor(mode);
        boolean validReach = corpse != null && (mode == Mode.GROUND
                ? corpse.isWithinReach(player)
                : player.position().distanceToSqr(stationAnchor) <= 49.0);
        if (corpse == null
                || corpse.getCorpseState() != expectedState
                || corpse.getRemainingSteps() <= 0
                || !corpse.canBeCarvedWith(knife)
                || !validReach) {
            finishCountdownTicks = FINISH_EXIT_TICKS;
        }
    }

    public record CameraPose(Vec3 pos, float yaw, float pitch) {}

    @Nullable
    public static CameraPose computeCameraPose(Vec3 naturalPos, float naturalYaw, float naturalPitch, float partialTick) {
        if (phase == Phase.NONE) {
            return null;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            return null;
        }
        CorpseEntity corpse = getActiveCorpse();
        if (corpse != null) {
            syncGeometry(corpse);
        }

        double now = nowSeconds();
        if (phase == Phase.ACTIVE) {
            double rawT = Mth.clamp((now - phaseStartSec) / INTRO_DURATION_SEC, 0.0, 1.0);
            double ease = 1.0 - Math.pow(1.0 - rawT, 3.0);

            Vec3 desiredCamPos = computeDesiredCameraPos(cutCenter, approachDir, mode, sizeTier);
            Vec3 leanTargetPos = resolveUnobstructedCamPos(player, cutCenter, desiredCamPos);
            leanYawDeg = computeLookYaw(leanTargetPos, cutCenter);
            leanPitchDeg = computeLookPitch(leanTargetPos, cutCenter);

            double kick = computeCameraKick(now);
            Vec3 kickedPos = leanTargetPos.add(approachDir.scale(-0.03 * kick)).add(0.0, -0.02 * kick, 0.0);
            float kickedPitch = (float) (leanPitchDeg + 1.8 * kick);

            Vec3 blendedPos = naturalPos.lerp(kickedPos, ease);
            float blendedYaw = Mth.rotLerp((float) ease, naturalYaw, leanYawDeg);
            float blendedPitch = Mth.lerp((float) ease, naturalPitch, kickedPitch);

            lastCamPos = blendedPos;
            lastCamYaw = blendedYaw;
            lastCamPitch = blendedPitch;
            return new CameraPose(blendedPos, blendedYaw, blendedPitch);
        }

        double rawT = Mth.clamp((now - phaseStartSec) / OUTRO_DURATION_SEC, 0.0, 1.0);
        double ease = 1.0 - Math.pow(1.0 - rawT, 3.0);
        Vec3 blendedPos = outroStartCamPos.lerp(naturalPos, ease);
        float blendedYaw = Mth.rotLerp((float) ease, outroStartYaw, naturalYaw);
        float blendedPitch = Mth.lerp((float) ease, outroStartPitch, naturalPitch);

        if (rawT >= 1.0) {
            stopImmediately();
        }
        return new CameraPose(blendedPos, blendedYaw, blendedPitch);
    }

    @SubscribeEvent
    public static void onRenderHand(RenderHandEvent event) {
        if (phase != Phase.NONE) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderPlayer(RenderPlayerEvent.Pre event) {
        Minecraft mc = Minecraft.getInstance();
        if (phase != Phase.NONE && mc.player != null && event.getEntity() == mc.player) {
            event.setCanceled(true);
        }
    }

    @SubscribeEvent
    public static void onRenderLevelStage(RenderLevelStageEvent event) {
        if (phase != Phase.ACTIVE || event.getStage() != RenderLevelStageEvent.Stage.AFTER_ENTITIES) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        CorpseEntity corpse = getActiveCorpse();
        if (player == null || mc.level == null || corpse == null || corpse.getRemainingSteps() <= 0) {
            return;
        }

        VIEW_PROJ.set(event.getProjectionMatrix()).mul(event.getModelViewMatrix()).invert(INVERSE_VIEW_PROJ);
        hasValidMatrices = true;

        syncGeometry(corpse);
        updateHands(mc, event.getCamera().getPosition());

        MultiBufferSource.BufferSource buffers = mc.renderBuffers().bufferSource();
        int light = LevelRenderer.getLightColor(mc.level, BlockPos.containing(cutCenter));
        Vec3 camPos = event.getCamera().getPosition();
        double plunge = chopPlunge();
        Vec3 activeRight = smoothRightHand.add(cutPlaneNormal.scale(-0.14 * plunge));
        Vec3 activeLeft = smoothLeftHand.add(cutPlaneNormal.scale(-0.018 * plunge));

        int tint = overMark ? MARK_HOVER_COLOR : MARK_BASE_COLOR;
        double chopAge = nowSeconds() - chopStartSec;
        if (chopAge >= 0.0 && chopAge < 0.22 && (1.0 - chopAge / 0.22) > 0.35) {
            tint = 0xFF000000 | (lastBloodColor & 0xFFFFFF);
        }

        float dashLen = switch (sizeTier) {
            case SMALL -> 0.045f;
            case MEDIUM -> 0.055f;
            case LARGE, COLOSSAL -> 0.072f;
        };
        CinematicCarvingRenderer.renderDashedCutLine(
                event.getPoseStack(), buffers, camPos,
                cutCenter, cutDir, cutPlaneNormal,
                lineHalfLen, dashLen, dashLen * 0.55f, 0.022f, tint
        );

        ItemStack knife = player.getMainHandItem();
        if (!knife.isEmpty()) {
            CinematicCarvingRenderer.renderHeldKnife(
                    event.getPoseStack(), buffers, camPos, knife,
                    activeRight, cutDir, cutPlaneNormal,
                    knifeScale, (float) (24.0 * plunge), light
            );
        }

        double introProgress = Mth.clamp((nowSeconds() - phaseStartSec) / INTRO_DURATION_SEC, 0.0, 1.0);
        if (introProgress > 0.20) {
            Vec3 rightWrist = CinematicCarvingRenderer.computeRightGripWrist(
                    activeRight, cutDir, cutPlaneNormal, approachRight);
            CinematicCarvingRenderer.renderFirstPersonArms(
                    event.getPoseStack(), buffers, camPos, player,
                    rightWrist, activeLeft, approachDir, light
            );
        }
        buffers.endBatch();
    }

    private static void updateHands(Minecraft mc, Vec3 camPos) {
        overMark = false;
        Vec3 desiredRight = cutCenter.add(cutPlaneNormal.scale(0.16));
        if (hasValidMatrices && mc.screen instanceof CinematicGroundCarvingScreen) {
            Vec3 hit = raycastPlane(mc, camPos, cutCenter, cutPlaneNormal);
            if (hit != null) {
                Vec3 vAxis = CinematicCarvingRenderer.safeNormalize(
                        cutPlaneNormal.cross(approachRight), new Vec3(0.0, 0.0, 1.0));
                Vec3 centerRef = mode == Mode.TABLE ? new Vec3(stationAnchor.x, cutCenter.y, stationAnchor.z) : cutCenter;
                Vec3 rel = hit.subtract(centerRef);
                double clampedU = Mth.clamp(rel.dot(approachRight), -0.58, 0.58);
                double clampedV = Mth.clamp(rel.dot(vAxis), -0.58, 0.58);
                Vec3 clampedHit = centerRef.add(approachRight.scale(clampedU)).add(vAxis.scale(clampedV));

                Vec3 delta = clampedHit.subtract(cutCenter);
                Vec3 perpDir = CinematicCarvingRenderer.safeNormalize(cutDir.cross(cutPlaneNormal), approachRight);
                double perp = delta.dot(perpDir);
                double along = delta.dot(cutDir);

                if (Math.abs(perp) < 0.20 && Math.abs(along) <= lineHalfLen + 0.10) {
                    overMark = true;
                    double snappedAlong = Mth.clamp(along, -lineHalfLen, lineHalfLen);
                    desiredRight = cutCenter.add(cutDir.scale(snappedAlong)).add(cutPlaneNormal.scale(0.15));
                } else {
                    desiredRight = clampedHit.add(cutPlaneNormal.scale(0.20));
                }
            }
        }
        targetRightHand = desiredRight;

        double now = nowSeconds();
        double dt = lastRenderSec < 0.0 ? 0.016 : Mth.clamp(now - lastRenderSec, 0.001, 0.08);
        lastRenderSec = now;

        Vec3 desiredLeft = computeLeftHoldPoint();
        if (!handsInitialized) {
            smoothRightHand = targetRightHand;
            smoothLeftHand = desiredLeft;
            handsInitialized = true;
        } else {
            double alpha = 1.0 - Math.exp(-dt * 22.0);
            smoothRightHand = smoothRightHand.lerp(targetRightHand, alpha);
            smoothLeftHand = smoothLeftHand.lerp(desiredLeft, alpha);
        }
    }

    @Nullable
    private static Vec3 raycastPlane(Minecraft mc, Vec3 camPos, Vec3 planePoint, Vec3 planeNormal) {
        int width = Math.max(1, mc.getWindow().getScreenWidth());
        int height = Math.max(1, mc.getWindow().getScreenHeight());
        float ndcX = (float) (2.0 * mc.mouseHandler.xpos() / width - 1.0);
        float ndcY = (float) (1.0 - 2.0 * mc.mouseHandler.ypos() / height);

        Vector4f near = INVERSE_VIEW_PROJ.transform(new Vector4f(ndcX, ndcY, -1.0f, 1.0f));
        Vector4f far = INVERSE_VIEW_PROJ.transform(new Vector4f(ndcX, ndcY, 1.0f, 1.0f));
        if (Math.abs(near.w) < 1.0e-5f || Math.abs(far.w) < 1.0e-5f) {
            return null;
        }
        near.div(near.w);
        far.div(far.w);

        Vec3 origin = camPos.add(near.x, near.y, near.z);
        Vec3 rayDir = new Vec3(far.x - near.x, far.y - near.y, far.z - near.z);
        double denom = rayDir.dot(planeNormal);
        if (Math.abs(denom) < 1.0e-4) {
            return null;
        }
        double t = planePoint.subtract(origin).dot(planeNormal) / denom;
        if (t <= 0.0 || t > 12.0) {
            return null;
        }
        return origin.add(rayDir.scale(t));
    }

    private static void syncGeometry(CorpseEntity corpse) {
        sizeTier = corpse.getSizeTier();
        lastBloodColor = corpse.resolveBloodColor();
        knifeScale = switch (sizeTier) {
            case SMALL -> 0.34f;
            case MEDIUM -> 0.42f;
            case LARGE -> 0.48f;
            case COLOSSAL -> 0.54f;
        };
        lineHalfLen = switch (sizeTier) {
            case SMALL -> 0.22f;
            case MEDIUM -> 0.32f;
            case LARGE, COLOSSAL -> 0.42f;
        };

        int maxSteps = Math.max(1, corpse.getMaxSteps());
        int stepIndex = Mth.clamp(maxSteps - corpse.getRemainingSteps(), 0, maxSteps - 1);
        float frac = maxSteps <= 1 ? 0.0f : (stepIndex / (float) (maxSteps - 1)) * 2.0f - 1.0f;

        if (mode == Mode.HOOK) {
            cutPlaneNormal = approachDir.scale(-1.0);
            double halfThickness = CinematicCarvingRenderer.computeHookHalfThickness(corpse);
            double verticalCenterY = stationAnchor.y + (sizeTier == SizeTier.SMALL ? 0.14 : -0.02);
            double lateralShift = (stepIndex % 2 == 0 ? 1.0 : -1.0) * (sizeTier == SizeTier.SMALL ? 0.05 : 0.09);
            cutCenter = new Vec3(corpse.getX(), verticalCenterY, corpse.getZ())
                    .add(cutPlaneNormal.scale(halfThickness + 0.04))
                    .add(approachRight.scale(lateralShift))
                    .add(0.0, -frac * (sizeTier == SizeTier.SMALL ? 0.12 : 0.18), 0.0);

            float angleRad = ((stepIndex % 2 == 0) ? 24.0f : -24.0f) * Mth.DEG_TO_RAD;
            Vec3 slantDir = new Vec3(0.0, -Math.cos(angleRad), 0.0)
                    .add(approachRight.scale(Math.sin(angleRad)));
            cutDir = CinematicCarvingRenderer.safeNormalize(slantDir, new Vec3(0.0, -1.0, 0.0));
            return;
        }

        cutPlaneNormal = new Vec3(0.0, 1.0, 0.0);
        double spread;
        Vec3 baseAnchor;
        float yawDeg;
        if (mode == Mode.TABLE) {
            double topY = corpse.getY() + CinematicCarvingRenderer.computeTableTopOffset(corpse);
            Vec3 localOffset = new Vec3(corpse.getX(), topY, corpse.getZ()).subtract(stationAnchor);
            baseAnchor = new Vec3(
                    stationAnchor.x + Mth.clamp(localOffset.x, -0.32, 0.32),
                    topY,
                    stationAnchor.z + Mth.clamp(localOffset.z, -0.32, 0.32)
            );
            spread = switch (sizeTier) {
                case SMALL -> 0.12;
                case MEDIUM -> 0.22;
                case LARGE -> 0.30;
                case COLOSSAL -> 0.35;
            };
            yawDeg = corpse.getStationYaw();
        } else {
            Vec3 torso = resolveTorsoPos(corpse);
            double topY = RagdollifiedClientBridge.computeGroundSurfaceY(
                    corpse, torso, CinematicCarvingRenderer.computeGroundTopOffset(corpse));
            baseAnchor = new Vec3(torso.x, topY, torso.z);
            spread = switch (sizeTier) {
                case SMALL -> 0.06;
                case MEDIUM -> 0.11;
                case LARGE -> 0.22;
                case COLOSSAL -> 0.30;
            };
            yawDeg = corpse.getYRot();
        }

        float yawRad = yawDeg * Mth.DEG_TO_RAD;
        Vec3 spine = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));
        cutCenter = baseAnchor.add(spine.scale(frac * spread));

        float slantRad = ((stepIndex % 2 == 0) ? 14.0f : -14.0f) * Mth.DEG_TO_RAD;
        double baseX = -spine.z;
        double baseZ = spine.x;
        double dirX = baseX * Math.cos(slantRad) - baseZ * Math.sin(slantRad);
        double dirZ = baseX * Math.sin(slantRad) + baseZ * Math.cos(slantRad);
        cutDir = CinematicCarvingRenderer.canonicalizeRightHandCutDir(
                new Vec3(dirX, 0.0, dirZ), approachDir, approachRight);
    }

    private static CorpseState expectedStateFor(Mode targetMode) {
        return switch (targetMode) {
            case GROUND -> CorpseState.GROUND;
            case TABLE -> CorpseState.TABLE;
            case HOOK -> CorpseState.HOOK;
        };
    }

    private static Vec3 resolveTorsoPos(CorpseEntity corpse) {
        return RagdollifiedClientBridge.getLiveTorsoPosition(corpse.getId())
                .orElseGet(corpse::position);
    }

    private static Vec3 computeLeftHoldPoint() {
        if (mode == Mode.HOOK) {
            return cutCenter
                    .add(approachRight.scale(-0.28))
                    .add(cutPlaneNormal.scale(-0.04))
                    .add(0.0, 0.05, 0.0);
        }
        return cutCenter
                .add(approachRight.scale(-0.32))
                .add(approachDir.scale(-0.06))
                .add(0.0, -0.02, 0.0);
    }

    private static double chopPlunge() {
        double age = nowSeconds() - chopStartSec;
        if (age < 0.0 || age >= CHOP_TOTAL_SEC) {
            return 0.0;
        }
        if (age < CHOP_DOWN_SEC) {
            return Mth.clamp(age / CHOP_DOWN_SEC, 0.0, 1.0);
        }
        return Math.max(0.0, 1.0 - (age - CHOP_DOWN_SEC) / CHOP_UP_SEC);
    }

    private static double computeCameraKick(double now) {
        double age = now - chopStartSec;
        if (age < 0.0 || age > 0.35) {
            return 0.0;
        }
        return 0.35 * Math.exp(-age * 13.0);
    }

    private static void spawnBloodParticles(Minecraft mc, Vec3 hitWorld) {
        if (mc.level == null) {
            return;
        }
        int rgb = lastBloodColor & 0xFFFFFF;
        float r = ((rgb >>> 16) & 0xFF) / 255.0f;
        float g = ((rgb >>> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        DustParticleOptions dust = new DustParticleOptions(new org.joml.Vector3f(r, g, b), 0.75f);
        for (int i = 0; i < 12; i++) {
            mc.level.addParticle(
                    dust,
                    hitWorld.x + (RANDOM.nextDouble() - 0.5) * 0.20,
                    hitWorld.y + 0.04 + RANDOM.nextDouble() * 0.08,
                    hitWorld.z + (RANDOM.nextDouble() - 0.5) * 0.20,
                    (RANDOM.nextDouble() - 0.5) * 0.10,
                    0.06 + RANDOM.nextDouble() * 0.12,
                    (RANDOM.nextDouble() - 0.5) * 0.10
            );
        }
    }

    private static Vec3 computeDesiredCameraPos(Vec3 target, Vec3 dir, Mode targetMode, SizeTier tier) {
        double back;
        double up;
        switch (targetMode) {
            case TABLE -> {
                back = switch (tier) {
                    case SMALL -> 1.05;
                    case MEDIUM -> 1.25;
                    case LARGE -> 1.55;
                    case COLOSSAL -> 1.95;
                };
                up = switch (tier) {
                    case SMALL -> 0.80;
                    case MEDIUM -> 0.92;
                    case LARGE -> 1.15;
                    case COLOSSAL -> 1.45;
                };
            }
            case HOOK -> {
                back = tier == SizeTier.SMALL ? 1.15 : 1.32;
                up = 0.16;
            }
            case GROUND -> {
                back = switch (tier) {
                    case SMALL -> 1.05;
                    case MEDIUM -> 1.25;
                    case LARGE -> 1.50;
                    case COLOSSAL -> 1.85;
                };
                up = switch (tier) {
                    case SMALL -> 0.80;
                    case MEDIUM -> 0.92;
                    case LARGE -> 1.12;
                    case COLOSSAL -> 1.38;
                };
            }
            default -> {
                back = 1.25;
                up = 0.90;
            }
        }
        return target.add(dir.scale(-back)).add(0.0, up, 0.0);
    }

    private static Vec3 chooseClearApproachDir(LocalPlayer player, CorpseEntity corpse, Mode targetMode, Vec3 initialDir) {
        double[] candidateOffsetsDeg = {0.0, 45.0, -45.0, 90.0, -90.0, 135.0, -135.0, 180.0};
        Vec3 bestDir = initialDir;
        double bestScore = -Double.MAX_VALUE;
        double hookHalfThickness = targetMode == Mode.HOOK ? CinematicCarvingRenderer.computeHookHalfThickness(corpse) : 0.0;
        double hookY = stationAnchor.y + (sizeTier == SizeTier.SMALL ? 0.14 : -0.02);

        for (double offsetDeg : candidateOffsetsDeg) {
            double rad = offsetDeg * Mth.DEG_TO_RAD;
            double cos = Math.cos(rad);
            double sin = Math.sin(rad);
            Vec3 candDir = CinematicCarvingRenderer.safeNormalize(
                    new Vec3(initialDir.x * cos - initialDir.z * sin, 0.0, initialDir.x * sin + initialDir.z * cos),
                    initialDir
            );
            Vec3 probeTarget = targetMode == Mode.HOOK
                    ? new Vec3(corpse.getX(), hookY, corpse.getZ()).add(candDir.scale(-(hookHalfThickness + 0.04)))
                    : cutCenter;
            Vec3 candCamPos = computeDesiredCameraPos(probeTarget, candDir, targetMode, sizeTier);

            BlockHitResult hit = player.level().clip(new ClipContext(
                    probeTarget, candCamPos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
            BlockPos camBlockPos = BlockPos.containing(candCamPos);
            boolean suffocating = player.level().getBlockState(camBlockPos).isSuffocating(player.level(), camBlockPos);

            if (hit.getType() == HitResult.Type.MISS && !suffocating) {
                return candDir;
            }

            double clearance = hit.getType() == HitResult.Type.MISS
                    ? probeTarget.distanceTo(candCamPos)
                    : hit.getLocation().distanceTo(probeTarget);
            double score = (suffocating ? 0.0 : 100.0) + clearance;
            if (score > bestScore) {
                bestScore = score;
                bestDir = candDir;
            }
        }
        return bestDir;
    }

    private static Vec3 resolveUnobstructedCamPos(LocalPlayer player, Vec3 target, Vec3 desiredCamPos) {
        BlockHitResult hit = player.level().clip(new ClipContext(
                target, desiredCamPos, ClipContext.Block.VISUAL, ClipContext.Fluid.NONE, player));
        if (hit.getType() == HitResult.Type.BLOCK) {
            Vec3 toDesired = desiredCamPos.subtract(target);
            double fullDist = toDesired.length();
            if (fullDist > 1.0e-4) {
                double hitDist = hit.getLocation().distanceTo(target);
                double safeDist = Math.max(Math.min(fullDist, 0.55), hitDist - 0.18);
                return target.add(toDesired.scale(safeDist / fullDist));
            }
        }
        return desiredCamPos;
    }

    private static float computeLookYaw(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        if (d.x * d.x + d.z * d.z < 1.0e-6) {
            return leanYawDeg;
        }
        return (float) (Mth.atan2(-d.x, d.z) * Mth.RAD_TO_DEG);
    }

    private static float computeLookPitch(Vec3 from, Vec3 to) {
        Vec3 d = to.subtract(from);
        double horiz = Math.hypot(d.x, d.z);
        if (horiz < 1.0e-4 && Math.abs(d.y) < 1.0e-4) {
            return leanPitchDeg;
        }
        return (float) (-Mth.atan2(d.y, Math.max(1.0e-4, horiz)) * Mth.RAD_TO_DEG);
    }

    private static double nowSeconds() {
        return System.nanoTime() / 1.0e9;
    }
}
