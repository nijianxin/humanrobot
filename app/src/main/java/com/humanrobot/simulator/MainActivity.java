package com.humanrobot.simulator;

import android.app.Activity;
import android.app.AlertDialog;
import android.graphics.Color;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.RadioGroup;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.Spinner;
import android.widget.TextView;
import android.opengl.GLSurfaceView;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int BG = Color.rgb(10, 17, 29);
    private static final int CARD = Color.rgb(18, 29, 46);
    private static final int CYAN = Color.rgb(68, 210, 235);
    private final RobotState robot = new RobotState();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ArrayList<float[]> recording = new ArrayList<>();
    private RobotRenderer renderer;
    private GLSurfaceView scene;
    private int selectedJoint;
    private boolean worldCoordinates;
    private boolean isRecording;
    private boolean isPlaying;
    private long lastPhysicsNanos;
    private long lastCaptureMillis;
    private long lastPlaybackMillis;
    private int playbackFrame;
    private Spinner jointSpinner;
    private SeekBar angleBar;
    private TextView angleLabel;
    private TextView coordinateHeading;
    private TextView massLabel;
    private TextView physicsStatus;
    private final SeekBar[] coordinateBars = new SeekBar[3];
    private final TextView[] coordinateLabels = new TextView[3];
    private final String[] axisNames = {"X", "Y", "Z"};

    private final Runnable simulationLoop = new Runnable() {
        @Override public void run() {
            long now = System.nanoTime();
            float dt = lastPhysicsNanos == 0 ? 0f : (now - lastPhysicsNanos) / 1_000_000_000f;
            lastPhysicsNanos = now;
            robot.step(dt);
            if (isRecording && System.currentTimeMillis() - lastCaptureMillis >= 100) {
                recording.add(robot.poseCopy());
                lastCaptureMillis = System.currentTimeMillis();
                if (recording.size() >= 600) stopRecording();
            }
            if (isPlaying && !recording.isEmpty()
                    && System.currentTimeMillis() - lastPlaybackMillis >= 100) {
                lastPlaybackMillis = System.currentTimeMillis();
                if (playbackFrame >= recording.size()) isPlaying = false;
                else {
                    robot.applyPose(recording.get(playbackFrame++));
                    refreshControls();
                }
            }
            updatePhysicsStatus();
            handler.postDelayed(this, 33);
        }
    };

    @Override protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        getWindow().setStatusBarColor(BG);
        getWindow().setNavigationBarColor(BG);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setBackgroundColor(BG);
        setContentView(root);

        TextView title = text("HUMANROBOT  /  R1 SIM", 17, Color.WHITE);
        title.setTypeface(null, android.graphics.Typeface.BOLD);
        title.setPadding(dp(18), dp(14), dp(18), dp(10));
        root.addView(title);

        scene = new GLSurfaceView(this);
        scene.setEGLContextClientVersion(2);
        scene.setPreserveEGLContextOnPause(true);
        renderer = new RobotRenderer(robot);
        scene.setRenderer(renderer);
        scene.setRenderMode(GLSurfaceView.RENDERMODE_CONTINUOUSLY);
        scene.setOnTouchListener(new View.OnTouchListener() {
            private float previousX;
            @Override public boolean onTouch(View view, MotionEvent event) {
                if (event.getAction() == MotionEvent.ACTION_DOWN) previousX = event.getX();
                else if (event.getAction() == MotionEvent.ACTION_MOVE) {
                    renderer.rotateView((event.getX() - previousX) * 0.6f);
                    previousX = event.getX();
                }
                return true;
            }
        });
        root.addView(scene, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1.15f));

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        root.addView(scroll, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        LinearLayout controls = new LinearLayout(this);
        controls.setOrientation(LinearLayout.VERTICAL);
        controls.setPadding(dp(14), dp(8), dp(14), dp(18));
        scroll.addView(controls);

        physicsStatus = text("", 12, Color.rgb(143, 166, 191));
        physicsStatus.setPadding(dp(4), dp(4), 0, dp(8));
        controls.addView(physicsStatus);

        LinearLayout physicsCard = card(controls);
        CheckBox gravity = new CheckBox(this);
        gravity.setText("重力模拟");
        gravity.setTextColor(Color.WHITE);
        gravity.setButtonTintList(android.content.res.ColorStateList.valueOf(CYAN));
        gravity.setChecked(true);
        physicsCard.addView(gravity);
        gravity.setOnCheckedChangeListener((button, checked) -> robot.setGravity(checked));
        CheckBox collisions = new CheckBox(this);
        collisions.setText("地面碰撞 / 弹性");
        collisions.setTextColor(Color.WHITE);
        collisions.setButtonTintList(android.content.res.ColorStateList.valueOf(CYAN));
        collisions.setChecked(true);
        physicsCard.addView(collisions);
        collisions.setOnCheckedChangeListener((button, checked) -> robot.setCollision(checked));
        massLabel = text("机器人总质量  18.0 kg", 13, Color.WHITE);
        physicsCard.addView(massLabel);
        SeekBar mass = new SeekBar(this);
        mass.setMax(790);
        mass.setProgress(170);
        mass.setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
        physicsCard.addView(mass);
        mass.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                float kg = 1f + value * 0.1f;
                robot.setMass(kg);
                massLabel.setText(String.format(Locale.US, "机器人总质量  %.1f kg", kg));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });

        LinearLayout jointCard = card(controls);
        TextView section = text("25 自由度关节控制", 15, Color.WHITE);
        section.setTypeface(null, android.graphics.Typeface.BOLD);
        jointCard.addView(section);
        jointSpinner = new Spinner(this);
        ArrayAdapter<String> adapter = new ArrayAdapter<>(this,
                android.R.layout.simple_spinner_item, RobotState.JOINTS);
        adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        jointSpinner.setAdapter(adapter);
        jointCard.addView(jointSpinner);
        jointSpinner.setOnItemSelectedListener(new android.widget.AdapterView.OnItemSelectedListener() {
            @Override public void onItemSelected(android.widget.AdapterView<?> parent, View view, int position, long id) {
                selectedJoint = position;
                refreshControls();
            }
            @Override public void onNothingSelected(android.widget.AdapterView<?> parent) {}
        });

        angleLabel = text("", 13, Color.WHITE);
        jointCard.addView(angleLabel);
        angleBar = new SeekBar(this);
        angleBar.setMax(3600);
        angleBar.setProgress(1800);
        angleBar.setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
        jointCard.addView(angleBar);
        angleBar.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                float angle = value / 10f - 180f;
                robot.setAngle(selectedJoint, angle);
                angleLabel.setText(String.format(Locale.US, "关节轴角度  %+.1f°", angle));
            }
            @Override public void onStartTrackingTouch(SeekBar bar) {}
            @Override public void onStopTrackingTouch(SeekBar bar) {}
        });

        RadioGroup frame = new RadioGroup(this);
        frame.setOrientation(RadioGroup.HORIZONTAL);
        Button jointFrame = new Button(this);
        jointFrame.setText("关节坐标");
        Button worldFrame = new Button(this);
        worldFrame.setText("世界坐标");
        frame.addView(jointFrame, new RadioGroup.LayoutParams(0, dp(44), 1f));
        frame.addView(worldFrame, new RadioGroup.LayoutParams(0, dp(44), 1f));
        jointCard.addView(frame);
        jointFrame.setOnClickListener(v -> {
            worldCoordinates = false;
            refreshControls();
        });
        worldFrame.setOnClickListener(v -> {
            worldCoordinates = true;
            refreshControls();
        });
        coordinateHeading = text("", 12, Color.rgb(143, 166, 191));
        jointCard.addView(coordinateHeading);
        for (int axis = 0; axis < 3; axis++) {
            final int axisIndex = axis;
            coordinateLabels[axis] = text("", 12, Color.WHITE);
            jointCard.addView(coordinateLabels[axis]);
            coordinateBars[axis] = new SeekBar(this);
            coordinateBars[axis].setMax(1000);
            coordinateBars[axis].setProgress(500);
            coordinateBars[axis].setProgressTintList(android.content.res.ColorStateList.valueOf(CYAN));
            jointCard.addView(coordinateBars[axis]);
            coordinateBars[axis].setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
                @Override public void onProgressChanged(SeekBar bar, int value, boolean fromUser) {
                    float meters = (value - 500) / 1000f;
                    robot.setOffset(selectedJoint, axisIndex, worldCoordinates, meters);
                    updateCoordinateLabel(axisIndex, meters);
                }
                @Override public void onStartTrackingTouch(SeekBar bar) {}
                @Override public void onStopTrackingTouch(SeekBar bar) {}
            });
        }

        LinearLayout recordingCard = card(controls);
        TextView recordTitle = text("动作示教", 15, Color.WHITE);
        recordTitle.setTypeface(null, android.graphics.Typeface.BOLD);
        recordingCard.addView(recordTitle);
        LinearLayout buttons = new LinearLayout(this);
        buttons.setOrientation(LinearLayout.HORIZONTAL);
        recordingCard.addView(buttons);
        Button recordButton = button("● 录制");
        Button stopButton = button("■ 停止");
        Button playButton = button("▶ 回放");
        buttons.addView(recordButton, new LinearLayout.LayoutParams(0, dp(46), 1f));
        buttons.addView(stopButton, new LinearLayout.LayoutParams(0, dp(46), 1f));
        buttons.addView(playButton, new LinearLayout.LayoutParams(0, dp(46), 1f));
        recordButton.setOnClickListener(v -> startRecording());
        stopButton.setOnClickListener(v -> stopRecording());
        playButton.setOnClickListener(v -> {
            if (recording.isEmpty()) {
                new AlertDialog.Builder(this).setMessage("请先录制一段示教动作。")
                        .setPositiveButton("知道了", null).show();
            } else {
                playbackFrame = 0;
                lastPlaybackMillis = 0;
                isPlaying = true;
            }
        });
        loadRecording();
        refreshControls();
    }

    private void refreshControls() {
        if (angleBar == null) return;
        angleBar.setProgress(Math.round((robot.getAngle(selectedJoint) + 180f) * 10f));
        angleLabel.setText(String.format(Locale.US, "关节轴角度  %+.1f°", robot.getAngle(selectedJoint)));
        coordinateHeading.setText((worldCoordinates ? "世界坐标" : "关节坐标")
                + " · X/Y/Z 偏移（米，范围 ±0.50）");
        for (int axis = 0; axis < 3; axis++) {
            float value = robot.getOffset(selectedJoint, axis, worldCoordinates);
            coordinateBars[axis].setProgress(Math.round(value * 1000f + 500f));
            updateCoordinateLabel(axis, value);
        }
    }

    private void updateCoordinateLabel(int axis, float value) {
        coordinateLabels[axis].setText(String.format(Locale.US, "%s  %+0.3f m", axisNames[axis], value));
    }

    private void updatePhysicsStatus() {
        RobotState.Snapshot s = robot.snapshot();
        physicsStatus.setText(String.format(Locale.US,
                "物理引擎  ·  g=9.81 m/s² %s  ·  碰撞 %s  ·  惯量 I=%.2f kg·m²",
                s.gravity ? "ON" : "OFF", s.collision ? "ON" : "OFF", s.mass * 0.42f));
    }

    private void startRecording() {
        recording.clear();
        recording.add(robot.poseCopy());
        isRecording = true;
        isPlaying = false;
        lastCaptureMillis = System.currentTimeMillis();
    }

    private void stopRecording() {
        if (!isRecording) return;
        isRecording = false;
        saveRecording();
    }

    private void saveRecording() {
        try {
            JSONArray frames = new JSONArray();
            for (float[] frame : recording) {
                JSONArray values = new JSONArray();
                for (float value : frame) values.put(value);
                frames.put(values);
            }
            getSharedPreferences("robot_sim", MODE_PRIVATE).edit()
                    .putString("last_recording", frames.toString()).apply();
        } catch (JSONException | RuntimeException error) {
            new AlertDialog.Builder(this).setMessage("示教动作保存失败：" + error.getMessage())
                    .setPositiveButton("关闭", null).show();
        }
    }

    private void loadRecording() {
        String encoded = getSharedPreferences("robot_sim", MODE_PRIVATE)
                .getString("last_recording", null);
        if (encoded == null) return;
        try {
            JSONArray frames = new JSONArray(encoded);
            for (int i = 0; i < frames.length(); i++) {
                JSONArray values = frames.getJSONArray(i);
                if (values.length() != 25 && values.length() != 175) continue;
                float[] frame = new float[175];
                for (int j = 0; j < values.length(); j++) frame[j] = (float) values.getDouble(j);
                recording.add(frame);
            }
        } catch (JSONException error) {
            new AlertDialog.Builder(this).setMessage("无法读取已保存的示教动作：" + error.getMessage())
                    .setPositiveButton("关闭", null).show();
        }
    }

    private LinearLayout card(LinearLayout parent) {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        layout.setPadding(dp(13), dp(10), dp(13), dp(10));
        layout.setBackgroundColor(CARD);
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        params.bottomMargin = dp(10);
        parent.addView(layout, params);
        return layout;
    }

    private TextView text(String value, int size, int color) {
        TextView view = new TextView(this);
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setGravity(Gravity.CENTER_VERTICAL);
        return view;
    }

    private Button button(String value) {
        Button button = new Button(this);
        button.setText(value);
        button.setTextColor(Color.WHITE);
        button.setAllCaps(false);
        return button;
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    @Override protected void onPause() {
        handler.removeCallbacks(simulationLoop);
        lastPhysicsNanos = 0;
        if (scene != null) scene.onPause();
        super.onPause();
    }

    @Override protected void onResume() {
        super.onResume();
        if (scene != null) scene.onResume();
        if (physicsStatus != null) handler.post(simulationLoop);
    }

    @Override protected void onDestroy() {
        handler.removeCallbacks(simulationLoop);
        stopRecording();
        super.onDestroy();
    }
}
