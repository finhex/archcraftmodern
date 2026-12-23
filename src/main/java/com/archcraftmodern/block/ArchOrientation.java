package com.archcraftmodern.block;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * Unified 24-orientation orthogonal transform (6 attached faces x 4 spins per face, all det = +1).
 * Shared by BOTH DynamicArchModel (visual mesh) and ArchBlock (VoxelShape collision/selection)
 * so visual geometry and hitbox alignment are mathematically guaranteed to match 1:1 on all 24 orientations.
 */
public final class ArchOrientation {
    private ArchOrientation() {}

    /**
     * Transforms a point in [0, 1]^3 around block center (0.5, 0.5, 0.5).
     * Local -Y (the block's bottom base) is placed flush against attachFace,
     * after rotating spin * 90 deg clockwise around the local Y axis.
     */
    public static void transformPoint(Direction attachFace, int spin, float x, float y, float z, float[] out) {
        transformVector(attachFace, spin, x - 0.5f, y - 0.5f, z - 0.5f, out);
        out[0] += 0.5f;
        out[1] += 0.5f;
        out[2] += 0.5f;
    }

    /**
     * Pure linear right-handed rotation (det = +1) for normals and centered vectors.
     */
    public static void transformVector(Direction attachFace, int spin, float vx, float vy, float vz, float[] out) {
        float sx;
        float sz;
        switch (spin & 3) {
            case 1 -> { sx = -vz; sz = vx; }
            case 2 -> { sx = -vx; sz = -vz; }
            case 3 -> { sx = vz; sz = -vx; }
            default -> { sx = vx; sz = vz; }
        }
        float sy = vy;

        switch (attachFace) {
            case DOWN -> { out[0] = sx;  out[1] = sy;  out[2] = sz; }
            case UP -> { out[0] = sx;  out[1] = -sy; out[2] = -sz; }
            case NORTH -> { out[0] = sx;  out[1] = -sz; out[2] = sy; }
            case SOUTH -> { out[0] = sx;  out[1] = sz;  out[2] = -sy; }
            case WEST -> { out[0] = sy;  out[1] = -sx; out[2] = sz; }
            case EAST -> { out[0] = -sy; out[1] = sx;  out[2] = sz; }
        }
    }

    /**
     * Exact orthogonal inverse (transpose of SIDE[attachFace] * TURN[spin]) mapping a world vector
     * back into local shape space (used by ArchPlacement Step D: M3.SIDE_TURN[side][0].imul(hit)).
     */
    public static void inverseTransformVector(Direction attachFace, int spin, float wx, float wy, float wz, float[] out) {
        float sx;
        float sy;
        float sz;
        switch (attachFace) {
            case DOWN -> { sx = wx;  sy = wy;  sz = wz; }
            case UP -> { sx = wx;  sy = -wy; sz = -wz; }
            case NORTH -> { sx = wx;  sy = wz;  sz = -wy; }
            case SOUTH -> { sx = wx;  sy = -wz; sz = wy; }
            case WEST -> { sx = -wy; sy = wx;  sz = wz; }
            case EAST -> { sx = wy;  sy = -wx; sz = wz; }
            default -> { sx = wx; sy = wy; sz = wz; }
        }
        switch (spin & 3) {
            case 1 -> { out[0] = sz;  out[1] = sy; out[2] = -sx; }
            case 2 -> { out[0] = -sx; out[1] = sy; out[2] = -sz; }
            case 3 -> { out[0] = -sz; out[1] = sy; out[2] = sx; }
            default -> { out[0] = sx; out[1] = sy; out[2] = sz; }
        }
    }

    public static Direction transformDirection(Direction attachFace, int spin, Direction localDir) {
        float[] v = new float[3];
        transformVector(attachFace, spin, localDir.getStepX(), localDir.getStepY(), localDir.getStepZ(), v);
        return Direction.getNearest(v[0], v[1], v[2]);
    }

    /**
     * Finds the unique spin in [0..3] on attachFace that aligns local NORTH (-Z, the shape's front)
     * with desiredFront (which must be perpendicular to attachFace).
     */
    public static int findSpinForFront(Direction attachFace, Direction desiredFront) {
        for (int s = 0; s < 4; s++) {
            if (transformDirection(attachFace, s, Direction.NORTH) == desiredFront) {
                return s;
            }
        }
        return 0;
    }

    private static void transformPointDouble(Direction attachFace, int spin, double x, double y, double z, double[] out) {
        double vx = x - 0.5;
        double vy = y - 0.5;
        double vz = z - 0.5;
        double sx;
        double sz;
        switch (spin & 3) {
            case 1 -> { sx = -vz; sz = vx; }
            case 2 -> { sx = -vx; sz = -vz; }
            case 3 -> { sx = vz; sz = -vx; }
            default -> { sx = vx; sz = vz; }
        }
        double sy = vy;

        switch (attachFace) {
            case DOWN -> { out[0] = sx + 0.5;  out[1] = sy + 0.5;  out[2] = sz + 0.5; }
            case UP -> { out[0] = sx + 0.5;  out[1] = -sy + 0.5; out[2] = -sz + 0.5; }
            case NORTH -> { out[0] = sx + 0.5;  out[1] = -sz + 0.5; out[2] = sy + 0.5; }
            case SOUTH -> { out[0] = sx + 0.5;  out[1] = sz + 0.5;  out[2] = -sy + 0.5; }
            case WEST -> { out[0] = sy + 0.5;  out[1] = -sx + 0.5; out[2] = sz + 0.5; }
            case EAST -> { out[0] = -sy + 0.5; out[1] = sx + 0.5;  out[2] = sz + 0.5; }
        }
    }

    public static VoxelShape transformShape(VoxelShape base, Direction attachFace, int spin) {
        if (attachFace == Direction.DOWN && (spin & 3) == 0) {
            return base;
        }
        VoxelShape[] result = new VoxelShape[]{Shapes.empty()};
        double[] a = new double[3];
        double[] b = new double[3];
        base.forAllBoxes((x0, y0, z0, x1, y1, z1) -> {
            transformPointDouble(attachFace, spin, x0, y0, z0, a);
            transformPointDouble(attachFace, spin, x1, y1, z1, b);
            double minX = Math.max(0.0, Math.min(a[0], b[0]));
            double minY = Math.max(0.0, Math.min(a[1], b[1]));
            double minZ = Math.max(0.0, Math.min(a[2], b[2]));
            double maxX = Math.min(1.0, Math.max(a[0], b[0]));
            double maxY = Math.min(1.0, Math.max(a[1], b[1]));
            double maxZ = Math.min(1.0, Math.max(a[2], b[2]));
            if (maxX > minX + 1e-6 && maxY > minY + 1e-6 && maxZ > minZ + 1e-6) {
                result[0] = Shapes.or(result[0], Shapes.box(minX, minY, minZ, maxX, maxY, maxZ));
            }
        });
        return result[0];
    }
}
