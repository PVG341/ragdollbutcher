package com.ragdollbutcher.block;

import com.ragdollbutcher.block.entity.ButcherTableBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;
import java.util.Queue;
import java.util.Set;

/**
 * Flood-fills connected {@link ModularButcherTableBlock} tiles on the same Y plane and locates
 * an unobstructed, unoccupied rectangle matching the required width x length for a corpse tier.
 */
public final class ButcherTableCluster {
    private static final int MAX_CLUSTER_TILES = 128;

    private ButcherTableCluster() {}

    public record TableRect(
            int minX,
            int minZ,
            int maxX,
            int maxZ,
            int y,
            BlockPos anchorPos,
            Vec3 centerPos,
            int span,
            float alignedYaw,
            List<BlockPos> tiles
    ) {}

    public static Optional<TableRect> findValidRectangle(ServerLevel level,
                                                         BlockPos clickedPos,
                                                         int reqW,
                                                         int reqL) {
        int width = Math.max(1, reqW);
        int length = Math.max(1, reqL);

        Set<BlockPos> freeTiles = collectFreeTiles(level, clickedPos);
        if (!freeTiles.contains(clickedPos)) {
            return Optional.empty();
        }

        double centroidX = 0.0;
        double centroidZ = 0.0;
        for (BlockPos p : freeTiles) {
            centroidX += p.getX() + 0.5;
            centroidZ += p.getZ() + 0.5;
        }
        centroidX /= freeTiles.size();
        centroidZ /= freeTiles.size();

        TableRect best = null;
        double bestDistSq = Double.MAX_VALUE;

        int[][] orientations = width == length
                ? new int[][]{{width, length}}
                : new int[][]{{width, length}, {length, width}};

        int y = clickedPos.getY();
        int clickX = clickedPos.getX();
        int clickZ = clickedPos.getZ();

        for (int[] dims : orientations) {
            int sizeX = dims[0];
            int sizeZ = dims[1];

            for (int minX = clickX - sizeX + 1; minX <= clickX; minX++) {
                for (int minZ = clickZ - sizeZ + 1; minZ <= clickZ; minZ++) {
                    int maxX = minX + sizeX - 1;
                    int maxZ = minZ + sizeZ - 1;
                    List<BlockPos> rectTiles = collectRectIfAllFree(freeTiles, minX, minZ, maxX, maxZ, y);
                    if (rectTiles == null) {
                        continue;
                    }

                    double cx = (minX + maxX + 1) * 0.5;
                    double cz = (minZ + maxZ + 1) * 0.5;
                    double dx = cx - centroidX;
                    double dz = cz - centroidZ;
                    double distSq = dx * dx + dz * dz;

                    if (distSq < bestDistSq) {
                        bestDistSq = distSq;
                        BlockPos anchor = new BlockPos(minX, y, minZ);
                        Vec3 center = new Vec3(cx, y + 1.0, cz);
                        int span = Math.min(sizeX, sizeZ);
                        float alignedYaw = sizeX >= sizeZ ? 90.0f : 0.0f;
                        best = new TableRect(minX, minZ, maxX, maxZ, y, anchor, center, span, alignedYaw, rectTiles);
                    }
                }
            }
        }

        return Optional.ofNullable(best);
    }

    private static Set<BlockPos> collectFreeTiles(ServerLevel level, BlockPos start) {
        Set<BlockPos> visited = new HashSet<>();
        Set<BlockPos> free = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();

        if (!isFreeTableTile(level, start)) {
            return free;
        }
        visited.add(start.immutable());
        queue.add(start.immutable());

        while (!queue.isEmpty() && free.size() < MAX_CLUSTER_TILES) {
            BlockPos current = queue.poll();
            free.add(current);

            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos neighbor = current.relative(dir);
                if (visited.add(neighbor) && isFreeTableTile(level, neighbor)) {
                    queue.add(neighbor);
                }
            }
        }
        return free;
    }

    private static boolean isFreeTableTile(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockState(pos).getBlock() instanceof ModularButcherTableBlock)) {
            return false;
        }
        if (!(level.getBlockEntity(pos) instanceof ButcherTableBlockEntity tableBe) || tableBe.isOccupied()) {
            return false;
        }
        BlockPos above = pos.above();
        return !level.getBlockState(above).isSolidRender(level, above);
    }

    private static List<BlockPos> collectRectIfAllFree(Set<BlockPos> freeTiles,
                                                       int minX, int minZ,
                                                       int maxX, int maxZ,
                                                       int y) {
        List<BlockPos> tiles = new ArrayList<>((maxX - minX + 1) * (maxZ - minZ + 1));
        for (int x = minX; x <= maxX; x++) {
            for (int z = minZ; z <= maxZ; z++) {
                BlockPos p = new BlockPos(x, y, z);
                if (!freeTiles.contains(p)) {
                    return null;
                }
                tiles.add(p);
            }
        }
        return tiles;
    }

    /**
     * Measures the bounding X width, Z length, and total connected tile count of a Butcher Table cluster.
     */
    public static int[] measureClusterBounds(Level level, BlockPos start) {
        if (!(level.getBlockState(start).getBlock() instanceof ModularButcherTableBlock)) {
            return new int[]{1, 1, 1};
        }
        Set<BlockPos> visited = new HashSet<>();
        Queue<BlockPos> queue = new ArrayDeque<>();
        BlockPos origin = start.immutable();
        visited.add(origin);
        queue.add(origin);

        int minX = origin.getX();
        int maxX = origin.getX();
        int minZ = origin.getZ();
        int maxZ = origin.getZ();

        while (!queue.isEmpty() && visited.size() < MAX_CLUSTER_TILES) {
            BlockPos current = queue.poll();
            minX = Math.min(minX, current.getX());
            maxX = Math.max(maxX, current.getX());
            minZ = Math.min(minZ, current.getZ());
            maxZ = Math.max(maxZ, current.getZ());

            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos neighbor = current.relative(dir);
                if (!visited.contains(neighbor)
                        && level.getBlockState(neighbor).getBlock() instanceof ModularButcherTableBlock) {
                    visited.add(neighbor.immutable());
                    queue.add(neighbor.immutable());
                }
            }
        }
        return new int[]{maxX - minX + 1, maxZ - minZ + 1, visited.size()};
    }
}
