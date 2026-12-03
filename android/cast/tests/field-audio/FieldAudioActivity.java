package local.aicodeck.pro8.cast;

import android.Manifest;
import android.app.Activity;
import android.content.pm.PackageManager;
import android.media.AudioFormat;
import android.media.AudioRecord;
import android.media.MediaRecorder;
import android.os.Bundle;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;

public final class FieldAudioActivity extends Activity {
    private static final int RATE = 48000;
    private static final int PLAY_BYTES = RATE * 4 / 50;
    private static final int MIC_BYTES = RATE * 2 / 50;
    private static final int MIC_BLOCKS = 350;
    private TextView status;
    private Button action;
    private Socket connection;
    private boolean playback;
    private String token;
    private int port;

    @Override public void onCreate(Bundle state) {
        super.onCreate(state);
        token = getIntent().getStringExtra("token");
        port = getIntent().getIntExtra("port", 0);
        playback = "speaker".equals(getIntent().getStringExtra("mode"));
        if (token == null || !token.matches("[0-9a-f]{32}") || port < 49152 || port > 65535) {
            finish();
            return;
        }
        getIntent().removeExtra("token");
        LinearLayout page = new LinearLayout(this);
        page.setOrientation(LinearLayout.VERTICAL);
        page.setPadding(32, 24, 32, 24);
        status = new TextView(this);
        status.setTextSize(24);
        status.setText(playback ? "USB 纯音频试音 · 无视频" : "USB 麦克风验收 · 点开始后才申请录音");
        page.addView(status);
        action = new Button(this);
        action.setText(playback ? "停止试音" : "开始录音");
        action.setOnClickListener(view -> {
            if (playback || connection != null) {
                finish();
            } else if (checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED) {
                startProbe();
            } else {
                requestPermissions(new String[]{Manifest.permission.RECORD_AUDIO}, 1);
                status.setText("授权后，再点一次开始录音。");
            }
        });
        page.addView(action);
        setContentView(page);
    }

    @Override public void onResume() {
        super.onResume();
        if (playback && token != null && !isFinishing()) startProbe();
    }

    @Override public void onPause() {
        Socket active = connection;
        connection = null;
        close(active);
        if (status != null && !isFinishing()) {
            action.setText(playback ? "停止试音" : "开始录音");
            status.setText(playback ? "USB 纯音频试音 · 无视频" : "录音已停止");
        }
        super.onPause();
    }

    private void startProbe() {
        Socket active = new Socket();
        connection = active;
        status.setText(playback ? "USB 试音中" : "正在采集麦克风 · 最长 7 秒");
        action.setText(playback ? "停止试音" : "停止录音");
        new Thread(() -> transfer(active), "field-audio").start();
    }

    private void transfer(Socket active) {
        String message = "测试已结束";
        try (Socket socket = active) {
            socket.connect(new InetSocketAddress("127.0.0.1", port), 2000);
            socket.setSoTimeout(2000);
            socket.setTcpNoDelay(true);
            DataOutputStream out = new DataOutputStream(socket.getOutputStream());
            out.writeUTF(token);
            if (playback) play(new DataInputStream(socket.getInputStream()));
            else record(out, new DataInputStream(socket.getInputStream()));
        } catch (IOException | RuntimeException error) {
            message = "测试已停止 · " + error.getClass().getSimpleName();
        }
        String result = message;
        runOnUiThread(() -> {
            if (connection != active) return;
            connection = null;
            status.setText(result);
            if (playback) action.setText("退出试音");
            else action.setText("开始录音");
        });
    }

    private void play(DataInputStream input) throws IOException {
        CastAudio player = new CastAudio(this, .25f);
        try {
            for (int size; (size = input.readUnsignedShort()) != 0;) {
                if (size != PLAY_BYTES) throw new IOException("unexpected sound block");
                byte[] pcm = new byte[size];
                input.readFully(pcm);
                player.offer(pcm);
            }
        } finally {
            player.close();
        }
    }

    private void record(DataOutputStream output, DataInputStream input) throws IOException {
        int format = AudioFormat.ENCODING_PCM_16BIT;
        int channels = AudioFormat.CHANNEL_IN_MONO;
        int minimum = AudioRecord.getMinBufferSize(RATE, channels, format);
        if (minimum <= 0) throw new IOException("recording configuration unavailable");
        AudioRecord mic = new AudioRecord(MediaRecorder.AudioSource.MIC, RATE,
            channels, format, Math.max(minimum, MIC_BYTES * 4));
        try {
            if (mic.getState() != AudioRecord.STATE_INITIALIZED) throw new IOException("microphone unavailable");
            mic.startRecording();
            byte[] pcm = new byte[MIC_BYTES];
            for (int index = 0; index < MIC_BLOCKS; index++) {
                int count = mic.read(pcm, 0, pcm.length);
                if (count <= 0 || count % 2 != 0) throw new IOException("microphone block unavailable");
                output.writeShort(count);
                output.write(pcm, 0, count);
                if (input.read() != 1) throw new IOException("microphone session closed");
            }
            output.writeShort(0);
        } finally {
            mic.release();
        }
    }

    private static void close(Socket active) {
        if (active == null) return;
        try { active.close(); } catch (IOException ignored) {}
    }
}
