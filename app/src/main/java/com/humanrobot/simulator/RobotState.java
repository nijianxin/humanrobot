package com.humanrobot.simulator;

final class RobotState {
    static final String[] JOINTS = {
            "躯干偏航", "躯干俯仰", "躯干侧倾", "颈部偏航", "颈部俯仰",
            "左肩偏航", "左肩外展", "左肩俯仰", "左肘屈伸", "左腕偏航", "左腕俯仰",
            "右肩偏航", "右肩外展", "右肩俯仰", "右肘屈伸", "右腕偏航", "右腕俯仰",
            "左髋偏航", "左髋外展", "左髋俯仰", "左膝屈伸",
            "右髋偏航", "右髋外展", "右髋俯仰", "右膝屈伸"
    };

    static final class Snapshot {
        final float[] angles;
        final float[][] jointOffsets;
        final float[][] worldOffsets;
        final float rootY;
        final float rootRoll;
        final float rootPitch;
        final float mass;
        final boolean gravity;
        final boolean collision;

        Snapshot(float[] angles, float[][] jointOffsets, float[][] worldOffsets,
                 float rootY, float rootRoll,
                 float rootPitch, float mass, boolean gravity, boolean collision) {
            this.angles = angles;
            this.jointOffsets = jointOffsets;
            this.worldOffsets = worldOffsets;
            this.rootY = rootY;
            this.rootRoll = rootRoll;
            this.rootPitch = rootPitch;
            this.mass = mass;
            this.gravity = gravity;
            this.collision = collision;
        }
    }

    private final float[] angles = new float[25];
    private final float[][] jointOffsets = new float[25][3];
    private final float[][] worldOffsets = new float[25][3];
    private float rootY;
    private float verticalVelocity;
    private float rootRoll;
    private float rootPitch;
    private float rollVelocity;
    private float pitchVelocity;
    private float mass = 18f;
    private boolean gravity = true;
    private boolean collision = true;

    synchronized void setAngle(int index, float value) {
        angles[index] = clamp(value, -180f, 180f);
    }

    synchronized void setOffset(int index, int axis, boolean world, float value) {
        (world ? worldOffsets : jointOffsets)[index][axis] = clamp(value, -0.5f, 0.5f);
    }

    synchronized float getAngle(int index) {
        return angles[index];
    }

    synchronized float getOffset(int index, int axis, boolean world) {
        return (world ? worldOffsets : jointOffsets)[index][axis];
    }

    synchronized void setGravity(boolean enabled) {
        gravity = enabled;
    }

    synchronized void setCollision(boolean enabled) {
        collision = enabled;
    }

    synchronized void setMass(float value) {
        mass = clamp(value, 1f, 80f);
    }

    synchronized float getMass() {
        return mass;
    }

    synchronized Snapshot snapshot() {
        float[][] local = new float[25][3];
        float[][] world = new float[25][3];
        for (int i = 0; i < 25; i++) {
            for (int axis = 0; axis < 3; axis++) {
                local[i][axis] = jointOffsets[i][axis];
                world[i][axis] = worldOffsets[i][axis];
            }
        }
        return new Snapshot(angles.clone(), local, world, rootY, rootRoll, rootPitch,
                mass, gravity, collision);
    }

    synchronized float[] poseCopy() {
        float[] pose = new float[175];
        System.arraycopy(angles, 0, pose, 0, angles.length);
        for (int i = 0; i < angles.length; i++) {
            System.arraycopy(jointOffsets[i], 0, pose, 25 + i * 3, 3);
            System.arraycopy(worldOffsets[i], 0, pose, 100 + i * 3, 3);
        }
        return pose;
    }

    synchronized void applyPose(float[] pose) {
        if (pose.length < 25) return;
        System.arraycopy(pose, 0, angles, 0, 25);
        if (pose.length >= 175) {
            for (int i = 0; i < 25; i++) {
                System.arraycopy(pose, 25 + i * 3, jointOffsets[i], 0, 3);
                System.arraycopy(pose, 100 + i * 3, worldOffsets[i], 0, 3);
            }
        }
    }

    synchronized void step(float dt) {
        if (Float.isNaN(dt) || dt <= 0f) return;
        dt = Math.min(dt, 0.04f);
        float comX = 0f;
        float comZ = 0f;
        for (int i = 0; i < angles.length; i++) {
            float radians = (float) Math.toRadians(angles[i]);
            comX += (float) Math.sin(radians) * (i >= 17 ? 0.0025f : 0.001f);
            comZ += (float) Math.sin(radians) * (i < 5 ? 0.001f : 0.0004f);
        }
        float inertia = Math.max(0.7f, mass * 0.42f);
        rollVelocity += (comX * mass * 9.81f / inertia - rootRoll * 2.8f) * dt;
        pitchVelocity += (comZ * mass * 9.81f / inertia - rootPitch * 2.8f) * dt;
        rootRoll += rollVelocity * dt;
        rootPitch += pitchVelocity * dt;

        if (gravity) {
            verticalVelocity -= 9.81f * dt;
            rootY += verticalVelocity * dt;
        }
        if (collision && rootY < 0f) {
            rootY = 0f;
            if (verticalVelocity < -0.25f) verticalVelocity *= -0.16f;
            else verticalVelocity = 0f;
            rollVelocity *= 0.72f;
            pitchVelocity *= 0.72f;
        }
        rootRoll = clamp(rootRoll, -0.75f, 0.75f);
        rootPitch = clamp(rootPitch, -0.75f, 0.75f);
    }

    synchronized void resetPhysics() {
        rootY = 0f;
        verticalVelocity = 0f;
        rootRoll = rootPitch = rollVelocity = pitchVelocity = 0f;
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
