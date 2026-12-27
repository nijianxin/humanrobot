package com.humanrobot.simulator;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class RobotRenderer implements GLSurfaceView.Renderer {
    private static final float[] CUBE = {
            -0.5f,-0.5f,-0.5f,  0.5f,-0.5f,-0.5f,  0.5f,0.5f,-0.5f, -0.5f,0.5f,-0.5f,
            -0.5f,-0.5f,0.5f,   0.5f,-0.5f,0.5f,   0.5f,0.5f,0.5f,  -0.5f,0.5f,0.5f
    };
    private static final short[] FACES = {
            0,1,2, 0,2,3, 4,6,5, 4,7,6, 0,4,5, 0,5,1,
            3,2,6, 3,6,7, 1,5,6, 1,6,2, 0,3,7, 0,7,4
    };
    private static final String VERTEX =
            "uniform mat4 uMVP; attribute vec3 aPosition; void main(){gl_Position=uMVP*vec4(aPosition,1.0);}";
    private static final String FRAGMENT =
            "precision mediump float; uniform vec4 uColor; void main(){gl_FragColor=uColor;}";
    private final RobotState state;
    private final FloatBuffer vertices;
    private final java.nio.ShortBuffer indexBuffer;
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] viewModel = new float[16];
    private int program;
    private int positionHandle;
    private int colorHandle;
    private int mvpHandle;
    private volatile float viewYaw = -12f;

    RobotRenderer(RobotState state) {
        this.state = state;
        vertices = ByteBuffer.allocateDirect(CUBE.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertices.put(CUBE).position(0);
        ByteBuffer indexBytes = ByteBuffer.allocateDirect(FACES.length * 2).order(ByteOrder.nativeOrder());
        indexBuffer = indexBytes.asShortBuffer();
        indexBuffer.put(FACES).position(0);
    }

    void rotateView(float delta) {
        viewYaw += delta;
    }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.035f, 0.055f, 0.09f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, shader(GLES20.GL_VERTEX_SHADER, VERTEX));
        GLES20.glAttachShader(program, shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT));
        GLES20.glLinkProgram(program);
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition");
        colorHandle = GLES20.glGetUniformLocation(program, "uColor");
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP");
    }

    @Override public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        float ratio = (float) width / Math.max(1, height);
        Matrix.frustumM(projection, 0, -ratio * 0.68f, ratio * 0.68f, -0.68f, 0.68f, 1.3f, 18f);
    }

    @Override public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        GLES20.glUseProgram(program);
        RobotState.Snapshot s = state.snapshot();
        Matrix.setLookAtM(view, 0, 0f, 1.45f, 4.7f, 0f, 0.85f, 0f, 0f, 1f, 0f);
        Matrix.rotateM(view, 0, viewYaw, 0f, 1f, 0f);
        drawFloor();

        Matrix.setIdentityM(model, 0);
        Matrix.translateM(model, 0, 0f, s.rootY, 0f);
        addWorldOffset(model, s.worldOffsets[0]);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(s.rootPitch), 1f, 0f, 0f);
        Matrix.rotateM(model, 0, (float) Math.toDegrees(s.rootRoll), 0f, 0f, 1f);
        Matrix.rotateM(model, 0, s.angles[0], 0f, 1f, 0f);
        translateLocal(model, s.jointOffsets[0]);
        addWorldOffset(model, s.worldOffsets[1]);
        Matrix.rotateM(model, 0, s.angles[1], 1f, 0f, 0f);
        translateLocal(model, s.jointOffsets[1]);
        addWorldOffset(model, s.worldOffsets[2]);
        Matrix.rotateM(model, 0, s.angles[2], 0f, 0f, 1f);
        translateLocal(model, s.jointOffsets[2]);
        drawBox(0f, 1.23f, 0f, 0.40f, 0.48f, 0.22f, 0.13f, 0.75f, 0.98f, 1f);
        drawBox(0f, 1.53f, 0f, 0.47f, 0.12f, 0.23f, 0.18f, 0.44f, 0.72f, 1f);

        float[] neck = model.clone();
        Matrix.translateM(neck, 0, 0f, 1.68f, 0f);
        addWorldOffset(neck, s.worldOffsets[3]);
        Matrix.rotateM(neck, 0, s.angles[3], 0f, 1f, 0f);
        translateLocal(neck, s.jointOffsets[3]);
        addWorldOffset(neck, s.worldOffsets[4]);
        Matrix.rotateM(neck, 0, s.angles[4], 1f, 0f, 0f);
        translateLocal(neck, s.jointOffsets[4]);
        drawBox(neck, 0f, 0.08f, 0f, 0.28f, 0.31f, 0.25f, 0.28f, 0.9f, 0.96f, 1f);
        drawBox(neck, 0f, 0.0f, 0.135f, 0.11f, 0.035f, 0.018f, 0.14f, 0.95f, 1f, 1f);

        drawArm(model, s, true);
        drawArm(model, s, false);
        drawLeg(model, s, true);
        drawLeg(model, s, false);
        drawAxes();
    }

    private void drawArm(float[] torso, RobotState.Snapshot s, boolean left) {
        int base = left ? 5 : 11;
        float side = left ? -1f : 1f;
        float[] m = torso.clone();
        Matrix.translateM(m, 0, side * 0.27f, 1.49f, 0f);
        addWorldOffset(m, s.worldOffsets[base]);
        Matrix.rotateM(m, 0, s.angles[base], 0f, 1f, 0f);
        translateLocal(m, s.jointOffsets[base]);
        addWorldOffset(m, s.worldOffsets[base + 1]);
        Matrix.rotateM(m, 0, side * s.angles[base + 1], 0f, 0f, 1f);
        translateLocal(m, s.jointOffsets[base + 1]);
        addWorldOffset(m, s.worldOffsets[base + 2]);
        Matrix.rotateM(m, 0, s.angles[base + 2], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 2]);
        drawBox(m, side * 0.17f, -0.18f, 0f, 0.17f, 0.40f, 0.17f,
                0.20f, 0.68f, 0.91f, 1f);
        Matrix.translateM(m, 0, 0f, -0.39f, 0f);
        addWorldOffset(m, s.worldOffsets[base + 3]);
        Matrix.rotateM(m, 0, side * s.angles[base + 3], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 3]);
        drawBox(m, side * 0.17f, -0.18f, 0f, 0.14f, 0.38f, 0.14f,
                0.85f, 0.9f, 0.96f, 1f);
        Matrix.translateM(m, 0, 0f, -0.37f, 0f);
        addWorldOffset(m, s.worldOffsets[base + 4]);
        Matrix.rotateM(m, 0, s.angles[base + 4], 0f, 1f, 0f);
        translateLocal(m, s.jointOffsets[base + 4]);
        addWorldOffset(m, s.worldOffsets[base + 5]);
        Matrix.rotateM(m, 0, s.angles[base + 5], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 5]);
        drawBox(m, 0f, -0.08f, 0f, 0.16f, 0.17f, 0.13f,
                0.35f, 0.83f, 0.96f, 1f);
    }

    private void drawLeg(float[] torso, RobotState.Snapshot s, boolean left) {
        int base = left ? 17 : 21;
        float side = left ? -1f : 1f;
        float[] m = torso.clone();
        Matrix.translateM(m, 0, side * 0.115f, 0.98f, 0f);
        addWorldOffset(m, s.worldOffsets[base]);
        Matrix.rotateM(m, 0, s.angles[base], 0f, 1f, 0f);
        translateLocal(m, s.jointOffsets[base]);
        addWorldOffset(m, s.worldOffsets[base + 1]);
        Matrix.rotateM(m, 0, side * s.angles[base + 1], 0f, 0f, 1f);
        translateLocal(m, s.jointOffsets[base + 1]);
        addWorldOffset(m, s.worldOffsets[base + 2]);
        Matrix.rotateM(m, 0, s.angles[base + 2], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 2]);
        drawBox(m, 0f, -0.22f, 0f, 0.19f, 0.48f, 0.20f,
                0.24f, 0.72f, 0.95f, 1f);
        Matrix.translateM(m, 0, 0f, -0.46f, 0f);
        addWorldOffset(m, s.worldOffsets[base + 3]);
        Matrix.rotateM(m, 0, s.angles[base + 3], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 3]);
        drawBox(m, 0f, -0.21f, 0f, 0.16f, 0.45f, 0.17f,
                0.91f, 0.94f, 0.98f, 1f);
        drawBox(m, 0f, -0.46f, 0.055f, 0.20f, 0.10f, 0.34f,
                0.16f, 0.55f, 0.83f, 1f);
    }

    private void drawFloor() {
        Matrix.setIdentityM(model, 0);
        for (int i = -5; i <= 5; i++) {
            drawBox(model, i * 0.25f, -0.045f, 0f, 0.006f, 0.006f, 2.5f,
                    0.12f, 0.2f, 0.29f, 1f);
            drawBox(model, 0f, -0.045f, i * 0.25f, 2.5f, 0.006f, 0.006f,
                    0.12f, 0.2f, 0.29f, 1f);
        }
        drawBox(model, 0f, -0.065f, 0f, 2.6f, 0.025f, 2.6f,
                0.055f, 0.09f, 0.13f, 1f);
    }

    private void drawAxes() {
        Matrix.setIdentityM(model, 0);
        drawBox(model, 0.24f, 0.01f, 0f, 0.48f, 0.012f, 0.012f, 1f, 0.18f, 0.16f, 1f);
        drawBox(model, 0f, 0.24f, 0f, 0.012f, 0.48f, 0.012f, 0.2f, 1f, 0.38f, 1f);
        drawBox(model, 0f, 0.01f, 0.24f, 0.012f, 0.012f, 0.48f, 0.22f, 0.52f, 1f, 1f);
    }

    private void drawBox(float x, float y, float z, float sx, float sy, float sz,
                         float r, float g, float b, float a) {
        drawBox(model, x, y, z, sx, sy, sz, r, g, b, a);
    }

    private void drawBox(float[] parent, float x, float y, float z, float sx, float sy, float sz,
                         float r, float g, float b, float a) {
        float[] object = parent.clone();
        Matrix.translateM(object, 0, x, y, z);
        Matrix.scaleM(object, 0, sx, sy, sz);
        Matrix.multiplyMM(viewModel, 0, view, 0, object, 0);
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0);
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
        GLES20.glUniform4f(colorHandle, r, g, b, a);
        vertices.position(0);
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 12, vertices);
        GLES20.glEnableVertexAttribArray(positionHandle);
        indexBuffer.position(0);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, FACES.length, GLES20.GL_UNSIGNED_SHORT, indexBuffer);
    }

    private static void translateLocal(float[] matrix, float[] offset) {
        Matrix.translateM(matrix, 0, offset[0], offset[1], offset[2]);
    }

    private static void addWorldOffset(float[] matrix, float[] offset) {
        matrix[12] += offset[0];
        matrix[13] += offset[1];
        matrix[14] += offset[2];
    }

    private static int shader(int type, String source) {
        int shader = GLES20.glCreateShader(type);
        GLES20.glShaderSource(shader, source);
        GLES20.glCompileShader(shader);
        return shader;
    }
}
