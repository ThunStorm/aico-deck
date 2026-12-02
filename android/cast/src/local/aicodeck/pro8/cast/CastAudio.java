package local.aicodeck.pro8.cast;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.SystemClock;
import android.util.Log;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

final class CastAudio {
    private static final int RATE = 48000;
    private final AudioManager manager;
    private static final int MAX_AGE_MS = 100;
    private static final int FOCUS_IDLE_MS = 850;
    private final ArrayBlockingQueue<Block> queue = new ArrayBlockingQueue<>(4);
    private static final class Block {
        final byte[] pcm;
        final long receivedAt = SystemClock.elapsedRealtime();

        Block(byte[] pcm) { this.pcm = pcm; }
    }
    private final Thread worker = new Thread(this::play, "cast-audio");
    private volatile boolean focused, lostFocus;
    private volatile float volume;
    private volatile boolean running = true;

    CastAudio(Context context, float volume) {
        this.volume = volume;
        manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        worker.start();
    }

    void offer(byte[] pcm) {
        Block block = new Block(pcm);
        if (!queue.offer(block)) {
            queue.poll();
            queue.offer(block);
        }
    }

    void setVolume(float value) { volume = value; }

    void close() {
        running = false;
        queue.clear();
        worker.interrupt();
    }

    private void play() {
        AudioAttributes attributes = new AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build();
        AudioFocusRequest focus = new AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
            .setAudioAttributes(attributes)
            .setOnAudioFocusChangeListener(change -> {
                if (change == AudioManager.AUDIOFOCUS_LOSS) lostFocus = true;
                focused = change == AudioManager.AUDIOFOCUS_GAIN && !lostFocus;
                if (!focused) queue.clear();
            }).build();
        AudioTrack track = null;
        boolean requested = false;
        long lastAudio = SystemClock.elapsedRealtime();
        float appliedVolume = -1;
        try {
            while (running) {
                Block block = queue.poll(requested ? 60 : FOCUS_IDLE_MS, TimeUnit.MILLISECONDS);
                long now = SystemClock.elapsedRealtime();
                if ((!focused || block == null && now - lastAudio >= FOCUS_IDLE_MS) &&
                    track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                    track.pause();
                    track.flush();
                }
                if (block == null) {
                    if (now - lastAudio >= FOCUS_IDLE_MS) {
                        if (requested) manager.abandonAudioFocusRequest(focus);
                        requested = focused = lostFocus = false;
                    }
                    continue;
                }
                lastAudio = block.receivedAt;
                if (now - lastAudio > MAX_AGE_MS || lostFocus) continue;
                if (!requested) {
                    focused = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                    requested = focused;
                    if (!requested) lostFocus = true;
                }
                if (!focused) continue;
                if (track == null) {
                    int channels = AudioFormat.CHANNEL_OUT_STEREO;
                    int bytes = AudioTrack.getMinBufferSize(RATE, channels, AudioFormat.ENCODING_PCM_16BIT);
                    track = new AudioTrack.Builder().setAudioAttributes(attributes)
                        .setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE).setChannelMask(channels)
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
                        .setBufferSizeInBytes(Math.max(bytes, RATE * 4 / 15))
                        .setTransferMode(AudioTrack.MODE_STREAM)
                        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY).build();
                    Log.i("AicoCast", "音频 AudioTrack PCM 48000 Hz 双声道，帧缓冲 " + track.getBufferSizeInFrames());
                }
                float level = volume;
                if (level != appliedVolume) {
                    track.setVolume(level);
                    appliedVolume = level;
                }
                if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) track.play();
                int offset = 0;
                while (offset < block.pcm.length && running && focused &&
                    SystemClock.elapsedRealtime() - block.receivedAt <= MAX_AGE_MS) {
                    int count = track.write(block.pcm, offset, block.pcm.length - offset, AudioTrack.WRITE_NON_BLOCKING);
                    if (count < 0) throw new IllegalStateException("AudioTrack write " + count);
                    if (count == 0) Thread.sleep(4);
                    offset += count;
                }
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (RuntimeException e) {
            Log.w("AicoCast", "音频输出失败", e);
        } finally {
            if (track != null) track.release();
            if (requested) manager.abandonAudioFocusRequest(focus);
        }
    }
}
