package com.ragdollbutcher.compat.diegesis;

import com.pockyl.diegesis.api.client.DiegesisParticles;
import com.pockyl.diegesis.api.client.MeshShape;
import com.pockyl.diegesis.api.client.NodeView;
import com.pockyl.diegesis.api.client.StationBehavior;
import com.pockyl.diegesis.api.client.StationView;
import com.pockyl.diegesis.api.event.SceneEvent;
import com.pockyl.diegesis.api.scene.Visual;
import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import com.ragdollbutcher.client.RagdollifiedClientBridge;
import com.ragdollbutcher.client.render.model.QuadrupedCarcassModel;
import com.ragdollbutcher.client.render.model.SmallCarcassModel;
import com.ragdollbutcher.data.SizeTier;
import com.ragdollbutcher.entity.CorpseEntity;
import com.ragdollbutcher.entity.CorpseState;
import net.minecraft.client.Minecraft;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

import javax.annotation.Nullable;
import java.util.List;
import java.util.Optional;

/**
 * Client-side Diegesis scene controller shared by the Modular Butcher Table and ground corpse stations.
 * Moves the floating 3D knife to track the cursor over the carcass, snaps onto the glowing dashed cut mark,
 * plays a sharp downward slash with blood droplet bursts on click, and frames the camera cleanly across tiers.
 */
final class ButcherTableBehavior implements StationBehavior {
    private static final ResourceLocation WHITE_CONCRETE =
            ResourceLocation.fromNamespaceAndPath("minecraft", "block/white_concrete");

    private static final float CHOP_DOWN_SEC = 0.05f;
    private static final float CHOP_UP_SEC = 0.14f;
    private static final float CHOP_TOTAL_SEC = CHOP_DOWN_SEC + CHOP_UP_SEC;
    private static final float MARK_FADE_SEC = 0.18f;
    private static final float KNIFE_CHOP_DIP_DEG = 24.0f;
    private static final long CLICK_DEBOUNCE_MS = 140L;

    private static final int MARK_BASE_COLOR = 0xD8FFF2CC;
    private static final int MARK_HOVER_COLOR = 0xFFFFFFEA;

    private final boolean groundMode;

    private float clock;
    private float chopAge = -1.0f;
    private float flashAge = -1.0f;
    private float markFade;
    private int lastMarkKey = Integer.MIN_VALUE;
    private int lastBloodColor = 0x9E1B1B;
    private long lastClickMs;
    @Nullable
    private Item lastKnifeItem;

    // Smoothed knife position & snap state in work-local scene pixels
    private float knifeX;
    private float knifeY = 9.0f;
    private float knifeZ;
    private float knifeScale = 0.65f;
    private boolean knifeInitialized;
    private boolean overMark;

    // Scene-local cached layout derived from synced station state or fallback corpse entity
    private boolean active = true;
    private int remainingSteps = 1;
    private int maxSteps = 1;
    private SizeTier sizeTier = SizeTier.MEDIUM;
    private int tableSpan = 1;
    private float workSceneX = 8.0f;
    private float workSceneY = 16.0f;
    private float workSceneZ = 8.0f;
    private float markHeightPx = 7.0f;
    private float activeCutLocalX;
    private float activeCutLocalZ;
    private float cutDirX = 1.0f;
    private float cutDirZ;
    private float activeCutYawDeg;

    ButcherTableBehavior(StationView ignoredView, boolean groundMode) {
        this.groundMode = groundMode;
    }

    @Override
    public void onOpen(StationView view) {
        clock = 0.0f;
        chopAge = -1.0f;
        flashAge = -1.0f;
        markFade = 0.0f;
        lastMarkKey = Integer.MIN_VALUE;
        lastKnifeItem = null;
        knifeInitialized = false;
        overMark = false;
        syncLayout(view, true);
        knifeX = activeCutLocalX;
        knifeZ = activeCutLocalZ;
        knifeY = markHeightPx + 2.8f;
    }

    @Override
    public void onSceneReady(StationView view) {
        syncLayout(view, true);
    }

    @Override
    public void onClose(StationView view) {
        view.setCarriedHidden(false);
        if (view.isFocused()) {
            view.releaseNode();
            view.stopGesture();
        }
    }

    @Override
    public void frame(StationView view, float dt) {
        float clampedDt = Math.min(Math.max(dt, 0.0f), 0.1f);
        clock += clampedDt;
        if (flashAge >= 0.0f) {
            flashAge += clampedDt;
            if (flashAge > 0.22f) {
                flashAge = -1.0f;
            }
        }
        if (markFade < 1.0f) {
            markFade = Math.min(1.0f, markFade + clampedDt / MARK_FADE_SEC);
        }

        syncLayout(view, false);
        updateWorkAndCamera(view);
        updateKnifeAndHand(view, clampedDt);
        updateMarks(view);
    }

    @Override
    public void onEvent(StationView view, SceneEvent event) {
        if (!(event instanceof SceneEvent.Click click)) {
            return;
        }
        if (!"surface".equals(click.node()) && !"carcass".equals(click.node())) {
            return;
        }
        if (click.button() != 0 && click.button() != 1) {
            return;
        }
        if (!active || remainingSteps <= 0) {
            return;
        }
        long now = System.currentTimeMillis();
        if (now - lastClickMs < CLICK_DEBOUNCE_MS) {
            return;
        }
        lastClickMs = now;

        float cutX = knifeInitialized ? knifeX : activeCutLocalX;
        float cutZ = knifeInitialized ? knifeZ : activeCutLocalZ;
        Vec3 hitWorld = view.toWorld(
                workSceneX + cutX,
                workSceneY + markHeightPx,
                workSceneZ + cutZ
        );
        CompoundTag payload = new CompoundTag();
        payload.putDouble(ButcherTableStation.KEY_CUT_X, hitWorld.x);
        payload.putDouble(ButcherTableStation.KEY_CUT_Y, hitWorld.y);
        payload.putDouble(ButcherTableStation.KEY_CUT_Z, hitWorld.z);
        view.sendAction(ButcherTableStation.ACTION_CUT, payload);
    }

    @Override
    public void onEffect(StationView view, ResourceLocation id, String node, CompoundTag data) {
        if (!ButcherTableStation.EFFECT_CUT.equals(id)) {
            return;
        }
        chopAge = 0.0f;
        flashAge = 0.0f;
        if (data.contains(ButcherTableStation.KEY_BLOOD_COLOR)) {
            lastBloodColor = data.getInt(ButcherTableStation.KEY_BLOOD_COLOR);
        }

        int cutIndex = data.getInt(ButcherTableStation.KEY_CUT_INDEX);
        view.playSound(SoundEvents.PLAYER_ATTACK_SWEEP, "marks", 0.45f, 1.12f + (cutIndex % 3) * 0.08f);

        Vector3f particleOrigin = resolveParticleScenePos(view, data);
        int argbBlood = 0xFF000000 | (lastBloodColor & 0xFFFFFF);
        Vector3f spread = new Vector3f(2.2f + sizeTier.ordinal() * 0.8f, 1.8f, 2.2f + sizeTier.ordinal() * 0.8f);
        view.spawnParticles(DiegesisParticles.DROPLET, particleOrigin, spread, 0.14f, 16, argbBlood);
    }

    private Vector3f resolveParticleScenePos(StationView view, CompoundTag data) {
        if (data.contains(ButcherTableStation.KEY_CUT_X)
                && data.contains(ButcherTableStation.KEY_CUT_Y)
                && data.contains(ButcherTableStation.KEY_CUT_Z)) {
            return worldToScene(
                    view,
                    data.getDouble(ButcherTableStation.KEY_CUT_X),
                    data.getDouble(ButcherTableStation.KEY_CUT_Y),
                    data.getDouble(ButcherTableStation.KEY_CUT_Z)
            );
        }
        return new Vector3f(workSceneX + knifeX, workSceneY + markHeightPx, workSceneZ + knifeZ);
    }

    private void syncLayout(StationView view, boolean initial) {
        CompoundTag data = view.state().data();
        CorpseEntity syncedCorpse = null;
        int corpseId = -1;
        if (data.contains(ButcherTableStation.KEY_CORPSE_ID)) {
            corpseId = data.getInt(ButcherTableStation.KEY_CORPSE_ID);
            if (corpseId >= 0) {
                Entity entity = view.level().getEntity(corpseId);
                if (entity instanceof CorpseEntity c && !c.isRemoved()) {
                    syncedCorpse = c;
                }
            }
        }

        if (data.contains(ButcherTableStation.KEY_MAX_STEPS)) {
            CorpseEntity corpse = syncedCorpse != null ? syncedCorpse : resolveFallbackCorpse(view);
            if (corpseId < 0 && corpse != null) {
                corpseId = corpse.getId();
            }
            active = data.getBoolean(ButcherTableStation.KEY_ACTIVE);
            remainingSteps = Math.max(0, data.getInt(ButcherTableStation.KEY_REMAINING_STEPS));
            maxSteps = Math.max(1, data.getInt(ButcherTableStation.KEY_MAX_STEPS));
            int tierOrdinal = Mth.clamp(data.getInt(ButcherTableStation.KEY_SIZE_TIER), 0, SizeTier.values().length - 1);
            sizeTier = SizeTier.values()[tierOrdinal];
            tableSpan = Math.max(1, data.getInt(ButcherTableStation.KEY_TABLE_SPAN));
            if (data.contains(ButcherTableStation.KEY_BLOOD_COLOR)) {
                lastBloodColor = data.getInt(ButcherTableStation.KEY_BLOOD_COLOR);
            }
            Optional<Vec3> liveTorso = (groundMode && corpseId >= 0)
                    ? RagdollifiedClientBridge.getLiveTorsoPosition(corpseId)
                    : Optional.empty();
            if (liveTorso.isPresent()) {
                Vec3 torso = liveTorso.get();
                Vector3f scenePos = worldToScene(view, torso.x, torso.y, torso.z);
                workSceneX = scenePos.x;
                workSceneY = scenePos.y;
                workSceneZ = scenePos.z;
            } else if (data.contains(ButcherTableStation.KEY_POS_X)) {
                Vector3f scenePos = worldToScene(
                        view,
                        data.getDouble(ButcherTableStation.KEY_POS_X),
                        data.getDouble(ButcherTableStation.KEY_POS_Y),
                        data.getDouble(ButcherTableStation.KEY_POS_Z)
                );
                workSceneX = scenePos.x;
                workSceneY = scenePos.y;
                workSceneZ = scenePos.z;
            }
            float yawDeg = data.getFloat(ButcherTableStation.KEY_YAW);
            float corpseWidth = Math.max(0.5f, data.getFloat(ButcherTableStation.KEY_WIDTH));
            float corpseHeight = Math.max(0.5f, data.getFloat(ButcherTableStation.KEY_HEIGHT));
            markHeightPx = computeMarkHeightPx(corpse, corpseWidth, corpseHeight);
            computeCutGeometry(view, yawDeg);
            return;
        }

        CorpseEntity fallbackCorpse = syncedCorpse != null ? syncedCorpse : resolveFallbackCorpse(view);
        if (fallbackCorpse != null) {
            active = fallbackCorpse.getRemainingSteps() > 0;
            remainingSteps = Math.max(0, fallbackCorpse.getRemainingSteps());
            maxSteps = Math.max(1, fallbackCorpse.getMaxSteps());
            sizeTier = fallbackCorpse.getSizeTier();
            tableSpan = Math.max(1, fallbackCorpse.getTableSpan());
            Vec3 pos = (groundMode ? RagdollifiedClientBridge.getLiveTorsoPosition(fallbackCorpse.getId()) : Optional.<Vec3>empty())
                    .orElseGet(fallbackCorpse::position);
            Vector3f scenePos = worldToScene(view, pos.x, pos.y, pos.z);
            workSceneX = scenePos.x;
            workSceneY = scenePos.y;
            workSceneZ = scenePos.z;
            markHeightPx = computeMarkHeightPx(fallbackCorpse, fallbackCorpse.getMobWidth(), fallbackCorpse.getMobHeight());
            float yawDeg = groundMode ? fallbackCorpse.getYRot() : fallbackCorpse.getStationYaw();
            computeCutGeometry(view, yawDeg);
        } else if (initial) {
            active = false;
            remainingSteps = 0;
            workSceneX = 8.0f;
            workSceneY = groundMode ? 0.0f : 16.0f;
            workSceneZ = 8.0f;
        }
    }

    @Nullable
    private CorpseEntity resolveFallbackCorpse(StationView view) {
        if (!groundMode) {
            if (view.level().getBlockEntity(view.pos()) instanceof ButcherTableBlockEntity tableBe) {
                return tableBe.findMountedCorpse(view.level());
            }
            return null;
        }
        Vec3 center = view.toWorld(8.0f, 0.0f, 8.0f);
        AABB box = new AABB(center, center).inflate(4.0);
        List<CorpseEntity> candidates = view.level().getEntitiesOfClass(
                CorpseEntity.class,
                box,
                c -> !c.isRemoved() && c.getCorpseState() == CorpseState.GROUND
        );
        CorpseEntity best = null;
        double bestDistSq = Double.MAX_VALUE;
        for (CorpseEntity candidate : candidates) {
            double distSq = candidate.position().distanceToSqr(center);
            if (distSq < bestDistSq) {
                bestDistSq = distSq;
                best = candidate;
            }
        }
        return best;
    }

    private float computeMarkHeightPx(@Nullable CorpseEntity corpse, float mobWidth, float mobHeight) {
        if (!groundMode) {
            if (corpse != null) {
                if (QuadrupedCarcassModel.supports(corpse.getMobTypeId())) {
                    float scale = QuadrupedCarcassModel.getHookScale(corpse.getMobTypeId(), corpse.isBabyCorpse());
                    float woolExtra = "minecraft:sheep".equals(corpse.getMobTypeId())
                            && corpse.getCarvingStage() == 0
                            && !corpse.getAppearanceTag().getBoolean("Sheared")
                            ? 0.65f * scale
                            : 0.0f;
                    return Mth.clamp(8.32f * scale + woolExtra + 1.0f, 4.5f, 16.0f);
                }
                if (SmallCarcassModel.supports(corpse.getMobTypeId())) {
                    float scale = SmallCarcassModel.getHookScale(corpse.isBabyCorpse());
                    return Mth.clamp(5.22f * scale + 0.9f, 3.2f, 10.0f);
                }
            }
            float span = Math.max(1, tableSpan);
            float fitScale = Math.min(1.0f, (span * 0.92f) / Math.max(1.0f, mobWidth));
            float halfWidth = (mobWidth * fitScale) * 0.5f;
            float topBlocks = Math.min(0.45f, halfWidth * 0.65f) + 0.04f + halfWidth;
            return Mth.clamp(topBlocks * 16.0f + 1.1f, 5.0f, 28.0f);
        }
        float minDim = Math.min(mobWidth, mobHeight);
        float avgDim = (mobWidth + mobHeight) * 0.5f;
        if (corpse != null) {
            Vec3 torso = RagdollifiedClientBridge.getLiveTorsoPosition(corpse.getId()).orElseGet(corpse::position);
            double baseOffset = Math.max(minDim * 0.44f, avgDim * 0.28f) + 0.07f;
            double surfaceY = RagdollifiedClientBridge.computeGroundSurfaceY(corpse, torso, baseOffset);
            return Mth.clamp((float) ((surfaceY - torso.y) * 16.0), 4.2f, 28.0f);
        }
        float halfBodyBlocks = Math.max(minDim * 0.44f, avgDim * 0.28f);
        return Mth.clamp(halfBodyBlocks * 16.0f + 1.2f, 4.2f, 20.0f);
    }

    private void computeCutGeometry(StationView view, float corpseYawDeg) {
        Vec3 origin = view.toWorld(0.0f, 0.0f, 0.0f);
        Vec3 bx = view.toWorld(16.0f, 0.0f, 0.0f).subtract(origin);
        Vec3 bz = view.toWorld(0.0f, 0.0f, 16.0f).subtract(origin);

        float rad = corpseYawDeg * Mth.DEG_TO_RAD;
        Vec3 corpseForwardWorld = new Vec3(-Mth.sin(rad), 0.0, Mth.cos(rad));
        float sx = (float) corpseForwardWorld.dot(bx);
        float sz = (float) corpseForwardWorld.dot(bz);
        float len = Mth.sqrt(sx * sx + sz * sz);
        if (len < 1.0e-4f) {
            sx = 0.0f;
            sz = 1.0f;
        } else {
            sx /= len;
            sz /= len;
        }

        int stepIndex = Mth.clamp(maxSteps - remainingSteps, 0, Math.max(0, maxSteps - 1));
        float frac = maxSteps <= 1 ? 0.0f : (stepIndex / (float) (maxSteps - 1)) * 2.0f - 1.0f;
        float spineSpread = groundMode
                ? switch (sizeTier) {
                    case SMALL -> 1.0f;
                    case MEDIUM -> 1.8f;
                    case LARGE -> 4.0f;
                    case COLOSSAL -> 6.5f;
                }
                : switch (sizeTier) {
                    case SMALL -> 2.0f;
                    case MEDIUM -> 3.5f;
                    case LARGE -> 7.0f;
                    case COLOSSAL -> 11.0f;
                };

        activeCutLocalX = sx * frac * spineSpread;
        activeCutLocalZ = sz * frac * spineSpread;

        // Cut runs perpendicular to the carcass spine with alternating slight slant per step.
        float slantRad = ((stepIndex % 2 == 0) ? 14.0f : -14.0f) * Mth.DEG_TO_RAD;
        float cos = Mth.cos(slantRad);
        float sin = Mth.sin(slantRad);
        float baseDirX = -sz;
        float baseDirZ = sx;
        cutDirX = baseDirX * cos - baseDirZ * sin;
        cutDirZ = baseDirX * sin + baseDirZ * cos;
        if (cutDirZ < 0.0f || (Math.abs(cutDirZ) < 1.0e-4f && cutDirX < 0.0f)) {
            cutDirX = -cutDirX;
            cutDirZ = -cutDirZ;
        }

        activeCutYawDeg = (float) (Mth.atan2(cutDirX, cutDirZ) * Mth.RAD_TO_DEG);
    }

    private void updateWorkAndCamera(StationView view) {
        view.node("work").ifPresent(work -> work.moveTo(workSceneX, workSceneY, workSceneZ, 0.0f));
        float carcassScale = switch (sizeTier) {
            case SMALL -> 0.85f;
            case MEDIUM -> 1.05f;
            case LARGE -> 1.6f;
            case COLOSSAL -> Math.max(2.2f, tableSpan * 0.48f);
        };
        view.node("carcass").ifPresent(carcass -> carcass.scaleTo(carcassScale, 0.0f));

        float extraUp = switch (sizeTier) {
            case SMALL -> -1.0f;
            case MEDIUM -> 2.0f;
            case LARGE -> 9.0f;
            case COLOSSAL -> 16.0f + Math.max(0, tableSpan - 5) * 2.5f;
        };
        float extraBack = switch (sizeTier) {
            case SMALL -> 0.0f;
            case MEDIUM -> 1.5f;
            case LARGE -> 5.0f;
            case COLOSSAL -> 9.0f + Math.max(0, tableSpan - 5) * 1.5f;
        };
        float baseY = groundMode ? 0.0f : 16.0f;
        view.moveCamera(
                workSceneX - 8.0f,
                (workSceneY - baseY) + (markHeightPx - 6.0f) * 0.45f + extraUp,
                (workSceneZ - 8.0f) - extraBack
        );
    }

    private void updateMarks(StationView view) {
        NodeView marks = view.node("marks").orElse(null);
        if (marks == null) {
            return;
        }
        boolean showMarks = active && remainingSteps > 0;
        marks.setVisible(showMarks);
        if (!showMarks) {
            lastMarkKey = Integer.MIN_VALUE;
            return;
        }

        marks.moveTo(activeCutLocalX, markHeightPx, activeCutLocalZ, 0.0f);
        marks.rotateTo(0.0f, activeCutYawDeg, 0.0f, 0.0f);

        int markKey = sizeTier.ordinal() * 31 + maxSteps * 13 + remainingSteps;
        if (markKey != lastMarkKey) {
            lastMarkKey = markKey;
            markFade = 0.0f;
            marks.setShape(buildDashedLineMesh(), WHITE_CONCRETE, true);
            marks.setLight(0x00F000F0);
        }

        int tint = overMark ? MARK_HOVER_COLOR : MARK_BASE_COLOR;
        if (flashAge >= 0.0f) {
            float pulse = 1.0f - Mth.clamp(flashAge / 0.22f, 0.0f, 1.0f);
            tint = lerpArgb(tint, 0xFF000000 | (lastBloodColor & 0xFFFFFF), pulse * 0.85f);
        }
        int alpha = Math.round(((tint >>> 24) & 0xFF) * markFade);
        marks.setTint((alpha << 24) | (tint & 0x00FFFFFF));
    }

    private MeshShape buildDashedLineMesh() {
        float halfLen = lineHalfLength();
        float dashLen;
        float gapLen;
        float halfWidth;
        switch (sizeTier) {
            case SMALL -> {
                dashLen = 0.75f;
                gapLen = 0.45f;
                halfWidth = 0.22f;
            }
            case MEDIUM -> {
                dashLen = 0.90f;
                gapLen = 0.50f;
                halfWidth = 0.28f;
            }
            case LARGE -> {
                dashLen = 1.15f;
                gapLen = 0.60f;
                halfWidth = 0.36f;
            }
            case COLOSSAL -> {
                dashLen = 1.45f;
                gapLen = 0.75f;
                halfWidth = 0.45f;
            }
            default -> {
                dashLen = 0.90f;
                gapLen = 0.50f;
                halfWidth = 0.28f;
            }
        }

        MeshShape.Builder builder = MeshShape.builder();
        float cursor = -halfLen;
        while (cursor < halfLen) {
            float segEnd = Math.min(halfLen, cursor + dashLen);
            if (segEnd - cursor > 0.1f) {
                addDashQuad(builder, -halfWidth, cursor, halfWidth, segEnd);
            }
            cursor = segEnd + gapLen;
        }
        return builder.build();
    }

    private float lineHalfLength() {
        return switch (sizeTier) {
            case SMALL -> 3.4f;
            case MEDIUM -> 5.2f;
            case LARGE -> 8.5f;
            case COLOSSAL -> 13.0f;
        };
    }

    private static void addDashQuad(MeshShape.Builder builder, float minX, float minZ, float maxX, float maxZ) {
        builder.corner(minX, 0.0f, minZ, 0.0f, 0.0f, 0.0f, 1.0f, 0.0f);
        builder.corner(minX, 0.0f, maxZ, 0.0f, 1.0f, 0.0f, 1.0f, 0.0f);
        builder.corner(maxX, 0.0f, maxZ, 1.0f, 1.0f, 0.0f, 1.0f, 0.0f);
        builder.corner(maxX, 0.0f, minZ, 1.0f, 0.0f, 0.0f, 1.0f, 0.0f);
    }

    private void updateKnifeAndHand(StationView view, float dt) {
        ItemStack knifeStack = resolveHeldKnife(view);
        boolean hasKnife = active && remainingSteps > 0 && !knifeStack.isEmpty();

        view.setCarriedHidden(hasKnife);
        if (view.isFocused()) {
            view.setHandItem(hasKnife ? knifeStack : ItemStack.EMPTY);
            if (hasKnife) {
                view.holdNode("knife");
            } else {
                view.releaseNode();
            }
        }

        NodeView knifeNode = view.node("knife").orElse(null);
        NodeView knifeTurn = view.node("knife_turn").orElse(null);
        if (knifeNode == null || knifeTurn == null) {
            return;
        }

        float desiredScale = switch (sizeTier) {
            case SMALL -> 0.50f;
            case MEDIUM -> 0.65f;
            case LARGE -> 0.80f;
            case COLOSSAL -> 0.95f;
        };
        if (hasKnife && (knifeStack.getItem() != lastKnifeItem || Math.abs(desiredScale - knifeScale) > 1.0e-3f)) {
            if (knifeStack.getItem() != lastKnifeItem) {
                lastKnifeItem = knifeStack.getItem();
                knifeNode.setVisual(Visual.ofItem(lastKnifeItem).withAnchor(new Vector3f(8.0f, 8.0f, 8.0f)));
                knifeNode.setTint(0xFFFFFFFF);
            }
            knifeScale = desiredScale;
            knifeNode.scaleTo(knifeScale, 0.0f);
        }

        boolean trackedByHand = view.trackedHand().isPresent();
        knifeNode.setVisible(hasKnife && !trackedByHand);
        if (!hasKnife) {
            chopAge = -1.0f;
            overMark = false;
            return;
        }

        float clampRadius = switch (sizeTier) {
            case SMALL -> 8.0f;
            case MEDIUM -> 12.0f;
            case LARGE -> 20.0f;
            case COLOSSAL -> 28.0f;
        };
        float snapRadius = switch (sizeTier) {
            case SMALL -> 2.4f;
            case MEDIUM -> 3.0f;
            case LARGE -> 4.0f;
            case COLOSSAL -> 5.0f;
        };

        float targetX = activeCutLocalX;
        float targetZ = activeCutLocalZ;
        float targetY = markHeightPx + 2.8f + (knifeScale - 0.65f) * 2.5f + Mth.sin(clock * 3.0f) * 0.25f;
        overMark = false;

        Optional<Vector3f> cursorOpt = view.cursorOn(workSceneY + markHeightPx);
        if (cursorOpt.isPresent()) {
            Vector3f cursor = cursorOpt.get();
            float rawX = Mth.clamp(cursor.x - workSceneX, -clampRadius, clampRadius);
            float rawZ = Mth.clamp(cursor.z - workSceneZ, -clampRadius, clampRadius);

            float dx = rawX - activeCutLocalX;
            float dz = rawZ - activeCutLocalZ;
            float normX = -cutDirZ;
            float normZ = cutDirX;
            float signedPerp = dx * normX + dz * normZ;
            float alongLine = dx * cutDirX + dz * cutDirZ;
            float halfLen = lineHalfLength();

            if (Math.abs(signedPerp) < snapRadius && Math.abs(alongLine) <= halfLen + 1.5f) {
                overMark = true;
                float clampedAlong = Mth.clamp(alongLine, -halfLen, halfLen);
                targetX = activeCutLocalX + cutDirX * clampedAlong;
                targetZ = activeCutLocalZ + cutDirZ * clampedAlong;
            } else {
                targetX = rawX;
                targetZ = rawZ;
                targetY += 0.7f;
            }
        }

        if (!knifeInitialized) {
            knifeX = targetX;
            knifeY = targetY;
            knifeZ = targetZ;
            knifeInitialized = true;
        } else {
            float alpha = 1.0f - (float) Math.exp(-dt * 22.0f);
            knifeX += (targetX - knifeX) * alpha;
            knifeY += (targetY - knifeY) * alpha;
            knifeZ += (targetZ - knifeZ) * alpha;
        }

        float displayY = knifeY;
        float chopDipDeg = 0.0f;
        if (chopAge >= 0.0f) {
            chopAge += dt;
            float plunge;
            if (chopAge < CHOP_DOWN_SEC) {
                plunge = Mth.clamp(chopAge / CHOP_DOWN_SEC, 0.0f, 1.0f);
            } else if (chopAge < CHOP_TOTAL_SEC) {
                plunge = Math.max(0.0f, 1.0f - (chopAge - CHOP_DOWN_SEC) / CHOP_UP_SEC);
            } else {
                plunge = 0.0f;
                chopAge = -1.0f;
            }
            displayY = Mth.lerp(plunge, knifeY, markHeightPx + 0.2f);
            chopDipDeg = Mth.lerp(plunge, 0.0f, KNIFE_CHOP_DIP_DEG);
        }

        float knifeYawDeg = activeCutYawDeg - 90.0f;
        knifeTurn.moveTo(knifeX, displayY, knifeZ, 0.0f);
        knifeTurn.rotateTo(0.0f, knifeYawDeg, 0.0f, 0.0f);
        knifeNode.rotateTo(0.0f, 0.0f, -chopDipDeg, 0.0f);
    }

    private static ItemStack resolveHeldKnife(StationView view) {
        ItemStack stack = view.heldStack();
        if (!stack.isEmpty()) {
            return stack;
        }
        var player = Minecraft.getInstance().player;
        return player != null ? player.getMainHandItem() : ItemStack.EMPTY;
    }

    private static Vector3f worldToScene(StationView view, double wx, double wy, double wz) {
        Vec3 origin = view.toWorld(0.0f, 0.0f, 0.0f);
        Vec3 bx = view.toWorld(16.0f, 0.0f, 0.0f).subtract(origin);
        Vec3 by = view.toWorld(0.0f, 16.0f, 0.0f).subtract(origin);
        Vec3 bz = view.toWorld(0.0f, 0.0f, 16.0f).subtract(origin);
        Vec3 rel = new Vec3(wx - origin.x, wy - origin.y, wz - origin.z);
        return new Vector3f(
                (float) (rel.dot(bx) * 16.0),
                (float) (rel.dot(by) * 16.0),
                (float) (rel.dot(bz) * 16.0)
        );
    }

    private static int lerpArgb(int a, int b, float t) {
        float clamped = Mth.clamp(t, 0.0f, 1.0f);
        int aa = (a >>> 24) & 0xFF;
        int ar = (a >>> 16) & 0xFF;
        int ag = (a >>> 8) & 0xFF;
        int ab = a & 0xFF;
        int ba = (b >>> 24) & 0xFF;
        int br = (b >>> 16) & 0xFF;
        int bg = (b >>> 8) & 0xFF;
        int bb = b & 0xFF;
        int oa = Math.round(Mth.lerp(clamped, aa, ba));
        int or = Math.round(Mth.lerp(clamped, ar, br));
        int og = Math.round(Mth.lerp(clamped, ag, bg));
        int ob = Math.round(Mth.lerp(clamped, ab, bb));
        return (oa << 24) | (or << 16) | (og << 8) | ob;
    }
}
