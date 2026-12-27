package com.humanrobot.simulator;

import android.opengl.GLES20;
import android.opengl.GLSurfaceView;
import android.opengl.Matrix;
import android.util.Log;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import javax.microedition.khronos.egl.EGLConfig;
import javax.microedition.khronos.opengles.GL10;

final class RobotRenderer implements GLSurfaceView.Renderer {
    private static final float[] CUBE = createCubeVertices();
    private static final short[] FACES = createCubeIndices();
    private static final String VERTEX =
            "uniform mat4 uMVP; uniform mat4 uModel; uniform mat4 uNormalMatrix; " +
            "attribute vec3 aPosition; attribute vec3 aNormal; varying vec3 vNormal; " +
            "varying vec3 vPosition; void main(){vec4 p=uModel*vec4(aPosition,1.0);" +
            "vPosition=p.xyz; vNormal=normalize(mat3(uNormalMatrix)*aNormal);" +
            "gl_Position=uMVP*vec4(aPosition,1.0);}";
    private static final String FRAGMENT =
            "precision mediump float; uniform vec4 uColor; varying vec3 vNormal; " +
            "varying vec3 vPosition; void main(){vec3 n=normalize(vNormal);" +
            "vec3 l=normalize(vec3(-0.45,0.82,0.58));" +
            "vec3 v=normalize(vec3(0.0,1.6,4.5)-vPosition);" +
            "float d=max(dot(n,l),0.0);" +
            "float s=pow(max(dot(reflect(-l,n),v),0.0),24.0);" +
            "float rim=pow(1.0-max(dot(n,v),0.0),3.0);" +
            "vec3 rgb=uColor.rgb*(0.30+0.70*d)+vec3(0.20)*s+uColor.rgb*0.08*rim;" +
            "gl_FragColor=vec4(rgb,uColor.a);}";
    private final RobotState state;
    private final FloatBuffer vertices;
    private final java.nio.ShortBuffer indexBuffer;
    private final FloatBuffer sphereVertices;
    private final java.nio.ShortBuffer sphereIndexBuffer;
    private final int sphereIndexCount;
    private final float[] projection = new float[16];
    private final float[] view = new float[16];
    private final float[] model = new float[16];
    private final float[] mvp = new float[16];
    private final float[] viewModel = new float[16];
    private final float[] inverse = new float[16];
    private final float[] normalMatrix = new float[16];
    private int program;
    private int positionHandle;
    private int normalHandle;
    private int colorHandle;
    private int mvpHandle;
    private int modelHandle;
    private int normalMatrixHandle;
    private volatile float viewYaw = -12f;

    RobotRenderer(RobotState state) {
        this.state = state;
        vertices = ByteBuffer.allocateDirect(CUBE.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        vertices.put(CUBE).position(0);
        ByteBuffer indexBytes = ByteBuffer.allocateDirect(FACES.length * 2).order(ByteOrder.nativeOrder());
        indexBuffer = indexBytes.asShortBuffer();
        indexBuffer.put(FACES).position(0);
        float[] sphere = createSphereVertices(16, 12);
        short[] sphereIndices = createSphereIndices(16, 12);
        sphereVertices = ByteBuffer.allocateDirect(sphere.length * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        sphereVertices.put(sphere).position(0);
        ByteBuffer sphereIndexBytes = ByteBuffer.allocateDirect(sphereIndices.length * 2)
                .order(ByteOrder.nativeOrder());
        sphereIndexBuffer = sphereIndexBytes.asShortBuffer();
        sphereIndexBuffer.put(sphereIndices).position(0);
        sphereIndexCount = sphereIndices.length;
    }

    void rotateView(float delta) {
        viewYaw += delta;
    }

    @Override public void onSurfaceCreated(GL10 gl, EGLConfig config) {
        GLES20.glClearColor(0.035f, 0.055f, 0.09f, 1f);
        GLES20.glEnable(GLES20.GL_DEPTH_TEST);
        int vertexShader = shader(GLES20.GL_VERTEX_SHADER, VERTEX);
        int fragmentShader = shader(GLES20.GL_FRAGMENT_SHADER, FRAGMENT);
        if (vertexShader == 0 || fragmentShader == 0) {
            program = 0;
            return;
        }
        program = GLES20.glCreateProgram();
        GLES20.glAttachShader(program, vertexShader);
        GLES20.glAttachShader(program, fragmentShader);
        GLES20.glLinkProgram(program);
        int[] linkStatus = new int[1];
        GLES20.glGetProgramiv(program, GLES20.GL_LINK_STATUS, linkStatus, 0);
        if (linkStatus[0] == 0) {
            Log.e("HumanRobot", "OpenGL program link failed: " + GLES20.glGetProgramInfoLog(program));
            GLES20.glDeleteProgram(program);
            program = 0;
            return;
        }
        positionHandle = GLES20.glGetAttribLocation(program, "aPosition");
        normalHandle = GLES20.glGetAttribLocation(program, "aNormal");
        colorHandle = GLES20.glGetUniformLocation(program, "uColor");
        mvpHandle = GLES20.glGetUniformLocation(program, "uMVP");
        modelHandle = GLES20.glGetUniformLocation(program, "uModel");
        normalMatrixHandle = GLES20.glGetUniformLocation(program, "uNormalMatrix");
        if (positionHandle < 0 || normalHandle < 0 || colorHandle < 0 || mvpHandle < 0
                || modelHandle < 0 || normalMatrixHandle < 0) {
            Log.e("HumanRobot", "OpenGL shader interface is incomplete");
            GLES20.glDeleteProgram(program);
            program = 0;
        }
        GLES20.glDeleteShader(vertexShader);
        GLES20.glDeleteShader(fragmentShader);
    }

    @Override public void onSurfaceChanged(GL10 gl, int width, int height) {
        GLES20.glViewport(0, 0, width, height);
        float ratio = (float) width / Math.max(1, height);
        Matrix.frustumM(projection, 0, -ratio * 0.68f, ratio * 0.68f, -0.68f, 0.68f, 1.3f, 18f);
    }

    @Override public void onDrawFrame(GL10 gl) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT | GLES20.GL_DEPTH_BUFFER_BIT);
        if (program == 0) return;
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
        drawSphere(neck, 0f, 0f, 0f, 0.055f, 0.18f, 0.78f, 0.92f, 1f);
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
        drawSphere(m, 0f, 0f, 0f, 0.105f, 0.78f, 0.85f, 0.91f, 1f);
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
        drawSphere(m, 0f, 0f, 0f, 0.078f, 0.12f, 0.66f, 0.86f, 1f);
        Matrix.rotateM(m, 0, side * s.angles[base + 3], 1f, 0f, 0f);
        translateLocal(m, s.jointOffsets[base + 3]);
        drawBox(m, side * 0.17f, -0.18f, 0f, 0.14f, 0.38f, 0.14f,
                0.85f, 0.9f, 0.96f, 1f);
        Matrix.translateM(m, 0, 0f, -0.37f, 0f);
        addWorldOffset(m, s.worldOffsets[base + 4]);
        drawSphere(m, 0f, 0f, 0f, 0.061f, 0.78f, 0.85f, 0.91f, 1f);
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
        drawSphere(m, 0f, 0f, 0f, 0.11f, 0.78f, 0.85f, 0.91f, 1f);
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
        drawSphere(m, 0f, 0f, 0f, 0.08f, 0.12f, 0.66f, 0.86f, 1f);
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
        drawMesh(object, vertices, indexBuffer, FACES.length, r, g, b, a);
    }

    private void drawSphere(float[] parent, float x, float y, float z, float radius,
                            float r, float g, float b, float a) {
        float[] object = parent.clone();
        Matrix.translateM(object, 0, x, y, z);
        Matrix.scaleM(object, 0, radius * 2f, radius * 2f, radius * 2f);
        drawMesh(object, sphereVertices, sphereIndexBuffer, sphereIndexCount, r, g, b, a);
    }

    private void drawMesh(float[] object, FloatBuffer vertexBuffer,
                         java.nio.ShortBuffer meshIndices, int indexCount,
                         float r, float g, float b, float a) {
        if (!Matrix.invertM(inverse, 0, object, 0)) return;
        Matrix.transposeM(normalMatrix, 0, inverse, 0);
        Matrix.multiplyMM(viewModel, 0, view, 0, object, 0);
        Matrix.multiplyMM(mvp, 0, projection, 0, viewModel, 0);
        GLES20.glUniformMatrix4fv(mvpHandle, 1, false, mvp, 0);
        GLES20.glUniformMatrix4fv(modelHandle, 1, false, object, 0);
        GLES20.glUniformMatrix4fv(normalMatrixHandle, 1, false, normalMatrix, 0);
        GLES20.glUniform4f(colorHandle, r, g, b, a);
        vertexBuffer.position(0);
        GLES20.glVertexAttribPointer(positionHandle, 3, GLES20.GL_FLOAT, false, 24, vertexBuffer);
        GLES20.glEnableVertexAttribArray(positionHandle);
        vertexBuffer.position(3);
        GLES20.glVertexAttribPointer(normalHandle, 3, GLES20.GL_FLOAT, false, 24, vertexBuffer);
        GLES20.glEnableVertexAttribArray(normalHandle);
        meshIndices.position(0);
        GLES20.glDrawElements(GLES20.GL_TRIANGLES, indexCount, GLES20.GL_UNSIGNED_SHORT, meshIndices);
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
        int[] compileStatus = new int[1];
        GLES20.glGetShaderiv(shader, GLES20.GL_COMPILE_STATUS, compileStatus, 0);
        if (compileStatus[0] == 0) {
            Log.e("HumanRobot", "OpenGL shader compile failed: " + GLES20.glGetShaderInfoLog(shader));
            GLES20.glDeleteShader(shader);
            return 0;
        }
        return shader;
    }

    private static float[] createCubeVertices() {
        float[][] faceVertices = {
                {-0.5f,-0.5f,0.5f, 0.5f,-0.5f,0.5f, 0.5f,0.5f,0.5f, -0.5f,0.5f,0.5f},
                {0.5f,-0.5f,-0.5f, -0.5f,-0.5f,-0.5f, -0.5f,0.5f,-0.5f, 0.5f,0.5f,-0.5f},
                {0.5f,-0.5f,0.5f, 0.5f,-0.5f,-0.5f, 0.5f,0.5f,-0.5f, 0.5f,0.5f,0.5f},
                {-0.5f,-0.5f,-0.5f, -0.5f,-0.5f,0.5f, -0.5f,0.5f,0.5f, -0.5f,0.5f,-0.5f},
                {-0.5f,0.5f,0.5f, 0.5f,0.5f,0.5f, 0.5f,0.5f,-0.5f, -0.5f,0.5f,-0.5f},
                {-0.5f,-0.5f,-0.5f, 0.5f,-0.5f,-0.5f, 0.5f,-0.5f,0.5f, -0.5f,-0.5f,0.5f}
        };
        float[][] normals = {
                {0f,0f,1f}, {0f,0f,-1f}, {1f,0f,0f},
                {-1f,0f,0f}, {0f,1f,0f}, {0f,-1f,0f}
        };
        float[] data = new float[6 * 4 * 6];
        int offset = 0;
        for (int face = 0; face < faceVertices.length; face++) {
            for (int vertex = 0; vertex < 4; vertex++) {
                System.arraycopy(faceVertices[face], vertex * 3, data, offset, 3);
                offset += 3;
                System.arraycopy(normals[face], 0, data, offset, 3);
                offset += 3;
            }
        }
        return data;
    }

    private static short[] createCubeIndices() {
        short[] indices = new short[36];
        for (short face = 0; face < 6; face++) {
            short base = (short) (face * 4);
            int offset = face * 6;
            indices[offset] = base;
            indices[offset + 1] = (short) (base + 1);
            indices[offset + 2] = (short) (base + 2);
            indices[offset + 3] = base;
            indices[offset + 4] = (short) (base + 2);
            indices[offset + 5] = (short) (base + 3);
        }
        return indices;
    }

    private static float[] createSphereVertices(int slices, int stacks) {
        float[] data = new float[(stacks + 1) * (slices + 1) * 6];
        int offset = 0;
        for (int stack = 0; stack <= stacks; stack++) {
            double phi = Math.PI * stack / stacks;
            float y = (float) (0.5 * Math.cos(phi));
            float ring = (float) (0.5 * Math.sin(phi));
            for (int slice = 0; slice <= slices; slice++) {
                double theta = 2.0 * Math.PI * slice / slices;
                float x = ring * (float) Math.cos(theta);
                float z = ring * (float) Math.sin(theta);
                data[offset++] = x;
                data[offset++] = y;
                data[offset++] = z;
                data[offset++] = x * 2f;
                data[offset++] = y * 2f;
                data[offset++] = z * 2f;
            }
        }
        return data;
    }

    private static short[] createSphereIndices(int slices, int stacks) {
        short[] indices = new short[slices * stacks * 6];
        int offset = 0;
        for (int stack = 0; stack < stacks; stack++) {
            for (int slice = 0; slice < slices; slice++) {
                short first = (short) (stack * (slices + 1) + slice);
                short second = (short) (first + slices + 1);
                indices[offset++] = first;
                indices[offset++] = second;
                indices[offset++] = (short) (first + 1);
                indices[offset++] = second;
                indices[offset++] = (short) (second + 1);
                indices[offset++] = (short) (first + 1);
            }
        }
        return indices;
    }
}
