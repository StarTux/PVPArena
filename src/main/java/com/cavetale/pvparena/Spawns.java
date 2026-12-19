package com.cavetale.pvparena;

import com.cavetale.area.struct.Area;
import com.cavetale.area.struct.AreasFile;
import com.cavetale.core.struct.Cuboid;
import com.cavetale.core.struct.Vec3i;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;
import lombok.Getter;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.block.Block;

/**
 * The spawn areas of a game world.
 */
public final class Spawns {
    public static final String AREAS_FILE_NAME = "pvparena";
    private final World world;
    @Getter private final AreasFile areasFile;
    @Getter private final List<Cuboid> areas = new ArrayList<>();
    private final Random random = new Random();

    public Spawns(final World world) {
        this.world = world;
        this.areasFile = AreasFile.load(world, AREAS_FILE_NAME);
        if (areasFile == null) {
            throw new IllegalStateException("No areas file: " + world.getName() + "/" + AREAS_FILE_NAME);
        }
        for (Area area : areasFile.find("spawn")) {
            areas.add(area.toCuboid());
        }
        Collections.shuffle(areas);
    }

    protected Cuboid findFarthestArea(List<Cuboid> usedSpawns) {
        int maxDistance = 0;
        Cuboid result = areas.get(0);
        for (Cuboid spawn : areas) {
            if (usedSpawns.contains(spawn)) continue;
            int minDistance = 0;
            Cuboid nearestSpawn = null;
            for (Cuboid usedSpawn : usedSpawns) {
                final int distance = spawn.getCenter().distanceSquared(usedSpawn.getCenter());
                if (nearestSpawn == null || distance < minDistance) {
                    nearestSpawn = usedSpawn;
                    minDistance = distance;
                }
            }
            if (minDistance > maxDistance) {
                maxDistance = minDistance;
                result = spawn;
            }
        }
        return result;
    }

    /**
     * Find a location in any spawn area, far away from the given
     * players.
     */
    protected Location findLocation(List<Vec3i> players) {
        return toLocation(findVector(findVectors(), players));
    }

    /**
     * Find a location in one spawn area, far away from the given
     * players.
     */
    protected Location findLocation(Cuboid area, List<Vec3i> players) {
        final List<Vec3i> allVectors = area.enumerate();
        final List<Vec3i> goodVectors = filterVectors(allVectors);
        // Stay within the area even if no space is ideal
        return toLocation(findVector(goodVectors.isEmpty() ? allVectors : goodVectors, players));
    }

    private Location toLocation(Vec3i vector) {
        final Location location = world.getBlockAt(vector.x, vector.y, vector.z).getLocation().add(0.5, 0.1, 0.5);
        location.setYaw((float) (random.nextDouble() * 360.0));
        return location;
    }

    private List<Vec3i> findVectors() {
        if (areas.isEmpty()) {
            return List.of(Vec3i.of(world.getSpawnLocation()));
        }
        Set<Vec3i> set = new HashSet<>();
        for (Cuboid cuboid : areas) {
            set.addAll(cuboid.enumerate());
        }
        List<Vec3i> result = filterVectors(set);
        if (result.isEmpty()) {
            return List.of(Vec3i.of(world.getSpawnLocation()));
        }
        return result;
    }

    private List<Vec3i> filterVectors(Collection<Vec3i> vectors) {
        List<Vec3i> result = new ArrayList<>();
        for (Vec3i vec : vectors) {
            Block block = vec.toBlock(world);
            Block below = block.getRelative(0, -1, 0);
            Block above = block.getRelative(0, 1, 0);
            if (block.isLiquid() || above.isLiquid()) continue;
            if (!block.getCollisionShape().getBoundingBoxes().isEmpty()) continue;
            if (!above.getCollisionShape().getBoundingBoxes().isEmpty()) continue;
            var bbs = below.getCollisionShape().getBoundingBoxes();
            if (bbs.size() != 1) continue;
            var bb = bbs.iterator().next();
            if (bb.getWidthX() != 1.0 || bb.getWidthZ() != 1.0 || bb.getHeight() != 1.0) continue;
            result.add(vec);
        }
        return result;
    }

    private Vec3i findVector(List<Vec3i> blocks, List<Vec3i> players) {
        if (blocks.size() == 1) return blocks.get(0);
        if (players.isEmpty()) {
            return blocks.get(random.nextInt(blocks.size()));
        }
        Vec3i result = null;
        int maxDist = 0;
        // Goal: Find the spawn location farthest away from any other player.
        for (Vec3i block : blocks) {
            int minDist = Integer.MAX_VALUE;
            // Find distance to closest player
            for (Vec3i player : players) {
                int dist = player.distanceSquared(block);
                if (dist < minDist) {
                    minDist = dist;
                }
            }
            // Update result if farther than best result
            if (result == null || minDist > maxDist) {
                maxDist = minDist;
                result = block;
            }
        }
        return result;
    }
}
