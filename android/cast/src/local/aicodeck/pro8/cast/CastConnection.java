package local.aicodeck.pro8.cast;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;

import java.io.BufferedInputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

final class CastConnection {
    interface Listener {
        void waiting(CastConnection from, String reason);
        void rejected(CastConnection from);
        void authenticated(CastConnection from);
        void sources(CastConnection from, String payload);
        void video(CastConnection from, int width, int height, boolean control, Long windowFramePts);
    }

    private static final String TAG = "AicoCast";
    private static final int PORT = 28761;
    private static final int HELLO = 1, OK = 2, REJECT = 3, CONFIG = 4, FRAME = 5,
        HEARTBEAT = 6, TOUCH = 7, SOURCES = 8, SELECT = 9, AUDIO = 10, RESET = 11, REOPEN = 12;
    private static final int MAX_FRAME = 2 * 1024 * 1024;
    private final Context context;
    private final Surface surface;
    private final String token;
    private final String reopenRequest;
    private final Listener listener;
    private volatile boolean closed;
    private volatile Socket socket;
    private volatile ArrayBlockingQueue<byte[]> touches;
    private final Thread worker = new Thread(this::run, "cast-receiver");

    CastConnection(Context context, Surface surface, String token, String reopenRequest, Listener listener) {
        this.context = context;
        this.surface = surface;
        this.token = token;
        this.reopenRequest = reopenRequest;
        this.listener = listener;
    }

    void start() { worker.start(); }

    void close() {
        closed = true;
        closeSocket(socket);
        worker.interrupt();
    }

    void sendTouch(int action, float x, float y, int dx, int dy, Long windowFramePts) {
        ByteBuffer message = ByteBuffer.allocate(windowFramePts == null ? 10 : 18)
            .put((byte) TOUCH).put((byte) action)
            .putShort((short) Math.round(x * 65535)).putShort((short) Math.round(y * 65535))
            .putShort((short) dx).putShort((short) dy);
        if (windowFramePts != null) message.putLong(windowFramePts);
        send(message.array());
    }

    void requestSources() { send(new byte[] {SOURCES}); }

    void selectSource(String id) {
        byte[] value = id.getBytes(StandardCharsets.UTF_8);
        byte[] message = ByteBuffer.allocate(1 + value.length).put((byte) SELECT).put(value).array();
        send(message);
    }

    private void send(byte[] message) {
        ArrayBlockingQueue<byte[]> queue = touches;
        if (queue != null && !queue.offer(message)) closeSocket(socket);
    }

    private void run() {
        long retryDelay = 700;
        String lastFailure = "";
        while (!closed) {
            try (Socket next = new Socket()) {
                socket = next;
                if (closed) return;
                next.connect(new InetSocketAddress("127.0.0.1", PORT), 1200);
                next.setSoTimeout(5500);
                next.setTcpNoDelay(true);
                if (token == null) {
                    write(new DataOutputStream(next.getOutputStream()), REOPEN,
                        reopenRequest.getBytes(StandardCharsets.US_ASCII));
                    // Keep the USB socket alive until the host reads and closes the request.
                    next.setSoTimeout(3000);
                    next.getInputStream().read();
                } else {
                    receive(next);
                    retryDelay = 700;
                }
            } catch (IOException | RuntimeException e) {
                if (closed) return;
                String reason = e.getClass().getSimpleName();
                if (!reason.equals(lastFailure)) Log.d(TAG, "会话结束: " + e);
                lastFailure = reason;
                listener.waiting(this, "等待 Mac 有线投屏…");
            } finally {
                touches = null;
                socket = null;
            }
            if (!closed) SystemClock.sleep(retryDelay);
            retryDelay = Math.min(retryDelay + 300, 2000);
        }
    }

    private void receive(Socket next) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(next.getInputStream(), 64 * 1024));
        DataOutputStream out = new DataOutputStream(next.getOutputStream());
        write(out, HELLO, ("VC2:" + token).getBytes(StandardCharsets.US_ASCII));
        int first = in.readUnsignedByte();
        if (in.readInt() != 0) throw new IOException("invalid handshake");
        if (first == REJECT) {
            closed = true;
            listener.rejected(this);
            return;
        }
        if (first != OK) throw new IOException("missing handshake");
        listener.authenticated(this);
        Decoder decoder = null;
        CastAudio audio = null;
        Thread sender = null;
        try {
            ArrayBlockingQueue<byte[]> queue = new ArrayBlockingQueue<>(64);
            sender = new Thread(() -> {
                try {
                    while (!next.isClosed()) {
                        byte[] touch = queue.take();
                        out.writeByte(touch[0]);
                        out.writeInt(touch.length - 1);
                        out.write(touch, 1, touch.length - 1);
                    }
                } catch (IOException e) {
                    closeSocket(next);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "cast-touch");
            touches = queue;
            sender.start();
            while (!closed) {
                int type = in.readUnsignedByte();
                int size = in.readInt();
                if (size < 0 || size > MAX_FRAME) throw new IOException("invalid packet length");
                if (type == HEARTBEAT && size == 0) continue;
                if (type == RESET && size <= 512) {
                    byte[] text = new byte[size];
                    in.readFully(text);
                    if (decoder != null) { decoder.stop(); decoder = null; }
                    if (audio != null) { audio.close(); audio = null; }
                    listener.waiting(this, new String(text, StandardCharsets.UTF_8));
                } else if (type == SOURCES && size <= 96 * 1024) {
                    byte[] text = new byte[size];
                    in.readFully(text);
                    listener.sources(this, new String(text, StandardCharsets.UTF_8));
                } else if (type == AUDIO && size > 0 && size <= 32 * 1024 && size % 4 == 0) {
                    byte[] pcm = new byte[size];
                    in.readFully(pcm);
                    if (audio == null) audio = new CastAudio(context);
                    audio.offer(pcm);
                } else if (type == CONFIG && size >= 11 && size <= 4096 && decoder == null) {
                    byte[] data = new byte[size];
                    in.readFully(data);
                    decoder = new Decoder(next, ByteBuffer.wrap(data));
                    decoder.start();
                } else if (type == FRAME && size > 9 && decoder != null) {
                    long pts = in.readLong();
                    boolean sync = in.readUnsignedByte() != 0;
                    byte[] frame = new byte[size - 9];
                    in.readFully(frame);
                    if (decoder.ready && decoder.frames.size() >= 9) {
                        throw new IOException("解码队列积压");
                    }
                    if (!decoder.frames.offer(new Frame(pts, sync, frame))) {
                        throw new IOException("解码器启动超时");
                    }
                } else {
                    throw new IOException("unexpected packet " + type);
                }
            }
        } finally {
            touches = null;
            closeSocket(next);
            if (sender != null) sender.interrupt();
            if (audio != null) audio.close();
            if (decoder != null) decoder.stop();
        }
    }

    private static void write(DataOutputStream stream, int type, byte[] payload) throws IOException {
        ByteBuffer packet = ByteBuffer.allocate(5 + payload.length);
        packet.put((byte) type).putInt(payload.length).put(payload);
        stream.write(packet.array());
    }

    private static void closeSocket(Socket socket) {
        if (socket != null) try { socket.close(); } catch (IOException ignored) {}
    }

    private static class Frame {
        final long pts;
        final boolean sync;
        final byte[] bytes;

        Frame(long pts, boolean sync, byte[] bytes) {
            this.pts = pts;
            this.sync = sync;
            this.bytes = bytes;
        }
    }

    private final class Decoder {
        final ArrayBlockingQueue<Frame> frames = new ArrayBlockingQueue<>(18);
        volatile boolean ready;
        final Thread thread = new Thread(this::decode, "cast-avc");
        final Socket peer;
        final MediaFormat format;
        final int width, height;
        final boolean control, window;

        Decoder(Socket peer, ByteBuffer config) throws IOException {
            this.peer = peer;
            width = config.getShort() & 65535;
            height = config.getShort() & 65535;
            int flags = config.get() & 255;
            control = (flags & 1) != 0;
            window = (flags & 2) != 0;
            int spsBytes = config.getShort() & 65535;
            if (width < 16 || width > 1280 || height < 16 || height > 800 ||
                spsBytes <= 0 || spsBytes >= config.remaining()) throw new IOException("invalid AVC config");
            byte[] sps = new byte[spsBytes], pps = new byte[config.remaining() - spsBytes];
            config.get(sps).get(pps);
            format = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, width, height);
            format.setByteBuffer("csd-0", ByteBuffer.wrap(sps));
            format.setByteBuffer("csd-1", ByteBuffer.wrap(pps));
            format.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, MAX_FRAME);
        }

        void start() { thread.start(); }

        void stop() {
            thread.interrupt();
            // If the receiver was interrupted by Activity exit, still serialize release
            // with any retry. The codec itself is exclusively owned by this worker.
            boolean interrupted = Thread.interrupted();
            try { thread.join(1000); } catch (InterruptedException e) { interrupted = true; }
            if (interrupted) Thread.currentThread().interrupt();
        }

        private void decode() {
            MediaCodec codec = null;
            long started = SystemClock.elapsedRealtime(), statsAt = started;
            int shown = 0, intervalFrames = 0;
            try {
                codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
                Log.i(TAG, "AVC " + codec.getName() + " " + width + "x" + height);
                codec.configure(format, surface, null, 0);
                codec.start();
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                Frame frame = null;
                boolean synced = false;
                Long windowFramePts = null;
                while (!peer.isClosed() && !closed && !Thread.currentThread().isInterrupted()) {
                    if (frame == null) frame = frames.poll(6, TimeUnit.MILLISECONDS);
                    if (frame != null && (synced || frame.sync)) {
                        int input = codec.dequeueInputBuffer(0);
                        if (input >= 0) {
                            ByteBuffer data = codec.getInputBuffer(input);
                            if (data == null || frame.bytes.length > data.remaining()) {
                                throw new IOException("AVC input too large");
                            }
                            data.put(frame.bytes);
                            if (!synced && window) windowFramePts = frame.pts;
                            codec.queueInputBuffer(input, 0, frame.bytes.length, frame.pts,
                                frame.sync ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0);
                            synced = true;
                            frame = null;
                        }
                    } else {
                        frame = null;
                    }
                    int output;
                    while ((output = codec.dequeueOutputBuffer(info, 0)) >= 0) {
                        codec.releaseOutputBuffer(output, true);
                        intervalFrames++;
                        if (++shown == 1) {
                            ready = true;
                            Log.i(TAG, "首帧 " + (SystemClock.elapsedRealtime() - started) + " ms");
                            listener.video(CastConnection.this, width, height, control, windowFramePts);
                        }
                    }
                    long now = SystemClock.elapsedRealtime();
                    if (now - statsAt >= 10000) {
                        Log.i(TAG, "提交显示 " + intervalFrames + " 帧 / " + (now - statsAt) + " ms");
                        statsAt = now;
                        intervalFrames = 0;
                    }
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (IOException | RuntimeException e) {
                Log.w(TAG, "AVC 解码失败", e);
                closeSocket(peer);
            } finally {
                if (codec != null) try { codec.release(); } catch (RuntimeException ignored) {}
            }
        }
    }
}
