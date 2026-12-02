package local.aicodeck.pro8.cast;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFocusRequest;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.util.Log;

import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

final class CastAudio {
    private static final int RATE = 48000;
    private final AudioManager manager;
    private final ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(6);
    private final Thread worker = new Thread(this::play, "cast-audio");
    private volatile boolean focused;
    private volatile boolean running = true;

    CastAudio(Context context) {
        manager = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        worker.start();
    }

    void offer(byte[] pcm) {
        if (!queue.offer(pcm)) {
            queue.poll();
            queue.offer(pcm);
        }
    }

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
                focused = change == AudioManager.AUDIOFOCUS_GAIN;
                if (!focused) queue.clear();
            }).build();
        AudioTrack track = null;
        boolean requested = false;
        try {
            while (running) {
                byte[] pcm = queue.poll(2000, TimeUnit.MILLISECONDS);
                if (pcm == null) {
                    if (track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause();
                        track.flush();
                    }
                    if (requested) manager.abandonAudioFocusRequest(focus);
                    requested = focused = false;
                    continue;
                }
                if (!requested) {
                    focused = manager.requestAudioFocus(focus) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
                    requested = focused;
                }
                if (!focused) {
                    if (track != null && track.getPlayState() == AudioTrack.PLAYSTATE_PLAYING) {
                        track.pause();
                        track.flush();
                    }
                    continue;
                }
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
                if (track.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) track.play();
                int offset = 0;
                while (offset < pcm.length && running && focused) {
                    int count = track.write(pcm, offset, pcm.length - offset, AudioTrack.WRITE_NON_BLOCKING);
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
