package com.ragdollbutcher.compat.cinematic;

import com.mojang.blaze3d.vertex.PoseStack;
import com.ragdollbutcher.block.ModularButcherTableBlock;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.menu.ButcherStationMenu;
import com.ragdollbutcher.network.StationCarvePayload;
import dev.dyslexic.cinematic.api.client.AddonMenuStation;
import dev.dyslexic.cinematic.client.CameraRig;
import dev.dyslexic.cinematic.client.Fx;
import dev.dyslexic.cinematic.client.Picking;
import dev.dyslexic.cinematic.client.Scene;
import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.network.PacketDistributor;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Random;

/**
 * First-person two-handed Cinematic Interactions scene for carving corpses on {@link ModularButcherTableBlock}.
 * Keeps the camera fixed close to the clicked table tile (even for Large/Colossal carcasses), steadies the flank
 * with the left hand, guides the knife magnetically along dashed cut lines, and exits smoothly on completion.
 */
final class CinematicButcherTableScene extends AddonMenuStation<ButcherStationMenu> {
    private static final double CHOP_DOWN_SEC = 0.055;
    private static final double CHOP_UP_SEC = 0.145;
    private static final double CHOP_TOTAL_SEC = CHOP_DOWN_SEC + CHOP_UP_SEC;
    private static final long CLICK_DEBOUNCE_MS = 140L;
    private static final int FINISH_EXIT_TICKS = 5;

    private static final int MARK_BASE_COLOR = 0xDCFFF2CC;
    private static final int MARK_HOVER_COLOR = 0xFFFFFFF0;

    private final Vec3 tileTop;
    private final Random random = new Random();

    private double chopStartClock = -10.0;
    private double flashStartClock = -10.0;
    private long lastClickMs;
    private int lastBloodColor = 0x9E1B1B;
    private int finishCountdownTicks = -1;

    private Vec3 cutCenter;
    private Vec3 cutDir;
    private double cutPlaneY;
    private float lineHalfLength = 0.30f;
    private float knifeScale = 0.42f;
    private SizeTier sizeTier = SizeTier.MEDIUM;

    private Vec3 targetRightHand;
    private Vec3 smoothRightHand;
    private Vec3 smoothLeftHand;
    private boolean handsInitialized;
    private boolean overMark;
    private double lastFrameClock = -1.0;

    CinematicButcherTableScene(BlockPos pos, Direction side) {
        super(pos, side, ButcherStationMenu.class, 0);
        this.tileTop = Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0);
        this.cutCenter = this.tileTop.add(0.0, 0.45, 0.0);
        this.cutPlaneY = this.cutCenter.y;
        this.cutDir = right();
        this.targetRightHand = this.cutCenter.add(0.0, 0.16, 0.0);
        this.smoothRightHand = rest(true);
        this.smoothLeftHand = rest(false);
    }

    @Override
    public Vec3 center() {
        return this.tileTop;
    }

    @Override
    public List<Vec3> approach(LocalPlayer player) {
        Vec3 stand = this.tileTop.add(side().scale(0.88));
        return List.of(new Vec3(stand.x, player.getY(), stand.z));
    }

    @Override
    public CameraRig.Pose lean() {
        // Keep fixed close camera near the clicked block regardless of corpse SizeTier.
        return new CameraRig.Pose(
                this.tileTop.add(side().scale(0.76)).add(0.0, 0.72, 0.0),
                this.side.getOpposite().toYRot(),
                42.0f,
                0.0f
        );
    }

    @Override
    public boolean showsInventory() {
        return false;
    }

    @Override
    public Vec3 rest(boolean rightHand) {
        return rightHand
                ? this.tileTop.add(side().scale(0.24)).add(right().scale(0.22)).add(0.0, 0.34, 0.0)
                : this.tileTop.add(side().scale(0.18)).add(right().scale(-0.24)).add(0.0, 0.28, 0.0);
    }

    @Override
    public void updateCursor(boolean overPanel) {
        CorpseEntity corpse = resolveMountedCorpse();
        syncGeometry(corpse);

        this.aim = null;
        this.overMark = false;
        Vec3 fallbackTarget = this.cutCenter.add(0.0, 0.16, 0.0);
        if (!overPanel && corpse != null && corpse.getRemainingSteps() > 0) {
            Vec3 hit = Picking.cursorOnPlane(this.cutPlaneY);
            if (hit != null) {
                double relX = Mth.clamp(hit.x - this.tileTop.x, -0.58, 0.58);
                double relZ = Mth.clamp(hit.z - this.tileTop.z, -0.58, 0.58);
                Vec3 clampedHit = new Vec3(this.tileTop.x + relX, this.cutPlaneY, this.tileTop.z + relZ);

                Vec3 delta = clampedHit.subtract(this.cutCenter);
                Vec3 normalInPlane = new Vec3(-this.cutDir.z, 0.0, this.cutDir.x);
                double perp = delta.dot(normalInPlane);
                double along = delta.dot(this.cutDir);

                if (Math.abs(perp) < 0.18 && Math.abs(along) <= this.lineHalfLength + 0.09) {
                    this.overMark = true;
                    double snappedAlong = Mth.clamp(along, -this.lineHalfLength, this.lineHalfLength);
                    Vec3 snapPoint = this.cutCenter.add(this.cutDir.scale(snappedAlong));
                    this.aim = snapPoint;
                    fallbackTarget = snapPoint.add(0.0, 0.15, 0.0);
                } else {
                    this.aim = clampedHit;
                    fallbackTarget = clampedHit.add(0.0, 0.20, 0.0);
                }
            }
        }
        this.targetRightHand = fallbackTarget;

        double now = Scene.clock();
        double dt = this.lastFrameClock < 0.0 ? 0.016 : Mth.clamp(now - this.lastFrameClock, 0.001, 0.08);
        this.lastFrameClock = now;

        Vec3 desiredLeft = computeLeftHoldPoint();
        if (!this.handsInitialized) {
            this.smoothRightHand = this.targetRightHand;
            this.smoothLeftHand = desiredLeft;
            this.handsInitialized = true;
        } else {
            double alpha = 1.0 - Math.exp(-dt * 22.0);
            this.smoothRightHand = this.smoothRightHand.lerp(this.targetRightHand, alpha);
            this.smoothLeftHand = this.smoothLeftHand.lerp(desiredLeft, alpha);
        }
    }

    @Override
    public void clearCursor() {
        this.aim = null;
        this.overMark = false;
    }

    @Override
    public Vec3 handTarget(Vec3 target, Vec3 shoulder, boolean carrying, double tap) {
        return target.add(0.0, 0.08, 0.0);
    }

    @Override
    public Vec3 heldItemPoint(Vec3 hand, Vec3 shoulder) {
        return hand.add(0.0, -0.04, 0.0);
    }

    @Nullable
    @Override
    public Vec3[] handsOverride() {
        if (Scene.phase != Scene.Phase.ACTIVE) {
            return null;
        }
        double plunge = chopPlunge();
        Vec3 rightPos = this.smoothRightHand.add(0.0, -0.14 * plunge, 0.0);
        Vec3 leftPos = this.smoothLeftHand.add(0.0, -0.018 * plunge, 0.0);
        return new Vec3[]{rightPos, leftPos};
    }

    @Override
    public double handsStiffness() {
        return 42.0;
    }

    @Override
    public double cameraKick() {
        double age = Scene.clock() - this.chopStartClock;
        if (age < 0.0 || age > 0.35) {
            return 0.0;
        }
        return 0.36 * Math.exp(-age * 13.0);
    }

    @Override
    public double flash() {
        double age = Scene.clock() - this.flashStartClock;
        if (age < 0.0 || age > 0.28) {
            return 0.0;
        }
        return 0.08 * Math.exp(-age * 16.0);
    }

    @Override
    public int flashColor() {
        return this.lastBloodColor & 0xFFFFFF;
    }

    @Override
    protected void act(int button, boolean shift) {
        if (button != 0 && button != 1) {
            return;
        }
        if (this.finishCountdownTicks >= 0) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null) {
            return;
        }
        CorpseEntity corpse = resolveMountedCorpse();
        ItemStack knife = player.getMainHandItem();
        if (corpse == null || corpse.isRemoved() || corpse.getRemainingSteps() <= 0 || !corpse.canBeCarvedWith(knife)) {
            return;
        }
        long nowMs = System.currentTimeMillis();
        if (nowMs - this.lastClickMs < CLICK_DEBOUNCE_MS) {
            return;
        }
        this.lastClickMs = nowMs;

        Vec3 hitWorld = new Vec3(this.smoothRightHand.x, this.cutPlaneY, this.smoothRightHand.z);
        this.lastBloodColor = corpse.resolveBloodColor();
        this.chopStartClock = Scene.clock();
        this.flashStartClock = this.chopStartClock;

        PacketDistributor.sendToServer(new StationCarvePayload(
                corpse.getId(), hitWorld.x, hitWorld.y, hitWorld.z));

        int cutIndex = Math.max(0, corpse.getMaxSteps() - corpse.getRemainingSteps());
        player.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, 0.45f, 1.12f + (cutIndex % 3) * 0.08f);
        spawnBloodSparks(hitWorld);
    }

    @Override
    public void tick() {
        super.tick();
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        if (player == null || mc.level == null) {
            Scene.leave();
            return;
        }
        if (player.hurtTime > 0) {
            Scene.leave();
            return;
        }
        if (this.finishCountdownTicks > 0) {
            this.finishCountdownTicks--;
            return;
        }
        if (this.finishCountdownTicks == 0) {
            this.finishCountdownTicks = -1;
            Scene.leave();
            return;
        }

        CorpseEntity corpse = resolveMountedCorpse();
        ItemStack knife = player.getMainHandItem();
        if (corpse == null || corpse.isRemoved() || corpse.getRemainingSteps() <= 0 || !corpse.canBeCarvedWith(knife)) {
            this.finishCountdownTicks = FINISH_EXIT_TICKS;
        }
    }

    @Override
    public boolean stillThere(Level level) {
        return level.getBlockState(this.pos).getBlock() instanceof ModularButcherTableBlock;
    }

    @Override
    protected Vec3 restPoint(int slot) {
        return this.cutCenter;
    }

    @Override
    public void renderScene(PoseStack pose, MultiBufferSource buffers, Camera camera, int light) {
        if (outro() || Scene.phase != Scene.Phase.ACTIVE) {
            return;
        }
        Minecraft mc = Minecraft.getInstance();
        LocalPlayer player = mc.player;
        CorpseEntity corpse = resolveMountedCorpse();
        if (player == null || corpse == null || corpse.getRemainingSteps() <= 0) {
            return;
        }
        ItemStack knife = player.getMainHandItem();
        if (knife.isEmpty()) {
            return;
        }
        double plunge = chopPlunge();
        Vec3 handWorld = this.smoothRightHand.add(0.0, -0.14 * plunge, 0.0);
        float dipDeg = (float) (24.0 * plunge);
        CinematicCarvingRenderer.renderHeldKnife(
                pose, buffers, camera.getPosition(), knife,
                handWorld, this.cutDir, new Vec3(0.0, 1.0, 0.0),
                this.knifeScale, dipDeg, light
        );
    }

    @Override
    public void renderWorld(PoseStack pose, MultiBufferSource buffers, Vec3 cameraPos, int light) {
        CorpseEntity corpse = resolveMountedCorpse();
        if (corpse == null || corpse.isRemoved() || corpse.getRemainingSteps() <= 0) {
            return;
        }
        int tint = this.overMark ? MARK_HOVER_COLOR : MARK_BASE_COLOR;
        double flashAge = Scene.clock() - this.flashStartClock;
        if (flashAge >= 0.0 && flashAge < 0.22) {
            float pulse = (float) (1.0 - flashAge / 0.22);
            if (pulse > 0.35f) {
                tint = 0xFF000000 | (this.lastBloodColor & 0xFFFFFF);
            }
        }
        float dashLen = switch (this.sizeTier) {
            case SMALL -> 0.045f;
            case MEDIUM -> 0.055f;
            case LARGE -> 0.070f;
            case COLOSSAL -> 0.085f;
        };
        CinematicCarvingRenderer.renderDashedCutLine(
                pose, buffers, cameraPos,
                this.cutCenter, this.cutDir, new Vec3(0.0, 1.0, 0.0),
                this.lineHalfLength, dashLen, dashLen * 0.55f, 0.018f, tint
        );
    }

    @Override
    public Component hint() {
        return Component.translatable("hint.ragdollbutcher.cinematic_carve");
    }

    @Nullable
    private CorpseEntity resolveMountedCorpse() {
        Minecraft mc = Minecraft.getInstance();
        if (mc.level != null && mc.level.getBlockEntity(this.pos) instanceof ButcherTableBlockEntity tableBe) {
            return tableBe.findMountedCorpse(mc.level);
        }
        return null;
    }

    private void syncGeometry(@Nullable CorpseEntity corpse) {
        if (corpse == null) {
            return;
        }
        this.sizeTier = corpse.getSizeTier();
        this.lastBloodColor = corpse.resolveBloodColor();
        this.knifeScale = switch (this.sizeTier) {
            case SMALL -> 0.34f;
            case MEDIUM -> 0.42f;
            case LARGE -> 0.48f;
            case COLOSSAL -> 0.54f;
        };
        this.lineHalfLength = switch (this.sizeTier) {
            case SMALL -> 0.22f;
            case MEDIUM -> 0.32f;
            case LARGE -> 0.42f;
            case COLOSSAL -> 0.48f;
        };

        this.cutPlaneY = corpse.getY() + CinematicCarvingRenderer.computeTableTopOffset(corpse);
        float yawRad = corpse.getStationYaw() * Mth.DEG_TO_RAD;
        Vec3 spine = new Vec3(-Mth.sin(yawRad), 0.0, Mth.cos(yawRad));

        int maxSteps = Math.max(1, corpse.getMaxSteps());
        int stepIndex = Mth.clamp(maxSteps - corpse.getRemainingSteps(), 0, maxSteps - 1);
        float frac = maxSteps <= 1 ? 0.0f : (stepIndex / (float) (maxSteps - 1)) * 2.0f - 1.0f;
        double spread = switch (this.sizeTier) {
            case SMALL -> 0.12;
            case MEDIUM -> 0.22;
            case LARGE -> 0.30;
            case COLOSSAL -> 0.35;
        };

        // Anchor center near the clicked tile if the carcass spans a large multi-block table.
        Vec3 rawAnchor = new Vec3(corpse.getX(), this.cutPlaneY, corpse.getZ());
        Vec3 localOffset = rawAnchor.subtract(this.tileTop);
        Vec3 clampedAnchor = new Vec3(
                this.tileTop.x + Mth.clamp(localOffset.x, -0.32, 0.32),
                this.cutPlaneY,
                this.tileTop.z + Mth.clamp(localOffset.z, -0.32, 0.32)
        );
        this.cutCenter = clampedAnchor.add(spine.scale(frac * spread));

        float slantRad = ((stepIndex % 2 == 0) ? 14.0f : -14.0f) * Mth.DEG_TO_RAD;
        double baseX = -spine.z;
        double baseZ = spine.x;
        double dirX = baseX * Math.cos(slantRad) - baseZ * Math.sin(slantRad);
        double dirZ = baseX * Math.sin(slantRad) + baseZ * Math.cos(slantRad);
        this.cutDir = CinematicCarvingRenderer.canonicalizeRightHandCutDir(
                new Vec3(dirX, 0.0, dirZ), forward(), right());
    }

    private Vec3 computeLeftHoldPoint() {
        return this.cutCenter
                .add(right().scale(-0.25))
                .add(side().scale(0.09))
                .add(0.0, -0.02, 0.0);
    }

    private double chopPlunge() {
        double age = Scene.clock() - this.chopStartClock;
        if (age < 0.0 || age >= CHOP_TOTAL_SEC) {
            return 0.0;
        }
        if (age < CHOP_DOWN_SEC) {
            return Mth.clamp(age / CHOP_DOWN_SEC, 0.0, 1.0);
        }
        return Math.max(0.0, 1.0 - (age - CHOP_DOWN_SEC) / CHOP_UP_SEC);
    }

    private void spawnBloodSparks(Vec3 hitWorld) {
        int rgb = this.lastBloodColor & 0xFFFFFF;
        float r = ((rgb >>> 16) & 0xFF) / 255.0f;
        float g = ((rgb >>> 8) & 0xFF) / 255.0f;
        float b = (rgb & 0xFF) / 255.0f;
        for (int i = 0; i < 14; i++) {
            double vx = (this.random.nextDouble() - 0.5) * 1.4;
            double vy = 0.7 + this.random.nextDouble() * 1.2;
            double vz = (this.random.nextDouble() - 0.5) * 1.4;
            Fx.spark(
                    hitWorld.add(0.0, 0.02, 0.0),
                    new Vec3(vx, vy, vz),
                    0.26 + this.random.nextDouble() * 0.22,
                    0.026f + this.random.nextFloat() * 0.015f,
                    r, g, b,
                    6.0,
                    0.035
            );
        }
    }
}
