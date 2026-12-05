package local.aicodeck.pro8.cast;

import android.content.Context;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Handler;
import android.os.Looper;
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
import java.util.concurrent.atomic.AtomicInteger;

final class CastConnection {
    interface Listener {
        void waiting(CastConnection from, String reason);
        void ended(CastConnection from, boolean retry, String reason);
        void authenticated(CastConnection from);
        void sources(CastConnection from, long generation, String payload);
        void textResult(CastConnection from, long generation, long request, boolean sent);
        void clipboard(CastConnection from, long generation, long request, int status, String text);
        void actionResult(CastConnection from, long generation, long request, int status);
        void congestion(CastConnection from, long generation, boolean congested, boolean reduced);
        default void focusResult(CastConnection from, long generation, long request, int status,
                                 byte[] token, int ttl, int[] geometry) {}
        default void editResult(CastConnection from, long generation, long request, int status,
                                byte[] token, long transaction) {}
        void video(CastConnection from, int width, int height, int flags, long generation);
    }

    interface DeckListener extends Listener {
        void deckResult(CastConnection from, long request, int status);
        void productivity(CastConnection from, int type, byte[] body);
        default void waiting(CastConnection from, String reason) {}
        default void sources(CastConnection from, long generation, String payload) {}
        default void textResult(CastConnection from, long generation, long request, boolean sent) {}
        default void clipboard(CastConnection from, long generation, long request, int status, String text) {}
        default void actionResult(CastConnection from, long generation, long request, int status) {}
        default void congestion(CastConnection from, long generation, boolean congested, boolean reduced) {}
        default void video(CastConnection from, int width, int height, int flags, long generation) {}
    }

    private static final String TAG = "AicoCast";
    private static final int PORT = 28761;
    private static final int HELLO = 1, OK = 2, REJECT = 3, CONFIG = 4, FRAME = 5,
        HEARTBEAT = 6, TOUCH = 7, SOURCES = 8, SELECT = 9, AUDIO = 10, RESET = 11, REOPEN = 12,
        STOP = 13, STATS = 14, CONTROL = 15, HOST_STATS = 16, KEY = 17, TEXT = 18, CLIPBOARD = 19, ACTION = 21, CONGESTION = 22, DECK_ACTION = 23;
    static final int AGENT = 24, TERMINAL = 25;
    private static final int FOCUS=26, FOCUS_RESULT=27, EDIT=28, EDIT_RESULT=29, FOCUS_INPUT=0x0200;
    static final int CAN_TOUCH = 1, WINDOW = 2, RECEIVER_WATCH = 4, LOW = 8;
    private static final int VERSION = 1, CAPABILITIES = 0x000f, RECEIVER_CONTROLS = 0x0010;
    private static final int VIRTUAL_INPUT = 0x0020, RECEIVER_FEATURES = 0x0040, DECK = 0x0080, PRODUCTIVITY = 0x0100;
    static final int CLIPBOARD_OFF = 0, CLIPBOARD_ON = 1, CLIPBOARD_PUSH = 2, CLIPBOARD_PULL = 3;
    static final int TEXT_LIMIT = 64 * 1024;
    private static final String INCOMPATIBLE = "请使用配套版本的 Mac 投屏应用";
    private static final int MAX_FRAME = 2 * 1024 * 1024;
    private final Context context;
    private final Surface surface;
    private final String token;
    private final String reopenRequest;
    private final Listener listener;
    private final String handoff;
    private volatile boolean closed;
    private volatile Socket socket;
    private volatile ArrayBlockingQueue<byte[]> touches;
    private volatile long epoch, generation;
    private long sequence;
    private volatile boolean focusInput;
    private boolean sharpMirror;
    private volatile boolean receiverControls, virtualInput, receiverFeatures, productivity;
    private volatile int[] hostSample, receiverSample;
    private volatile boolean sound;
    private float volume;
    private CastAudio audio;
    private final Thread worker = new Thread(this::run, "cast-receiver");

    CastConnection(Context context, Surface surface, String token, String reopenRequest, boolean sound, float volume, Listener listener) {
        this(context, surface, token, reopenRequest, sound, volume, null, listener);
    }

    CastConnection(Context context, Surface surface, String token, String reopenRequest,
                   boolean sound, float volume, String handoff, Listener listener) {
        this.context = context;
        this.surface = surface;
        this.token = token;
        this.reopenRequest = reopenRequest;
        this.listener = listener;
        this.handoff = handoff;
        this.sound = sound;
        this.volume = volume;
    }

    void start() { worker.start(); }

    synchronized void close(int reason) {
        if (closed) return;
        closed = true;
        stopAudio();
        Socket peer = socket;
        ArrayBlockingQueue<byte[]> queue = touches;
        if (queue == null || reason == 0) {
            closeSocket(peer);
            return;
        }
        queue.clear();
        queue.offer(ByteBuffer.allocate(10).put((byte) STOP).putLong(epoch).put((byte) reason).array());
        new Handler(Looper.getMainLooper()).postDelayed(() -> closeSocket(peer), 150);
    }

    boolean isCurrent(long source) { return !closed && source == generation; }

    synchronized long sendTouch(int action, float x, float y, int dx, int dy, long source) {
        if (source == 0 || !isCurrent(source) || (action >= 8 && !virtualInput)) return 0;
        ByteBuffer message = control(TOUCH, 9, source).put((byte) action)
            .putShort((short) Math.round(x * 65535)).putShort((short) Math.round(y * 65535))
            .putShort((short) dx).putShort((short) dy);
        return send(message.array()) ? sequence : 0;
    }

    boolean hasFocusInput() { return focusInput; }

    synchronized long bindFocus(long click, long source) {
        if (!focusInput || source == 0 || click <= 0 || !isCurrent(source)) return 0;
        return send(control(FOCUS,25,source).put((byte)1).putLong(click).put(new byte[16]).array()) ? sequence : 0;
    }

    synchronized void revokeFocus(byte[] token, long source) {
        if (focusInput && token != null && token.length == 16 && source != 0 && isCurrent(source)) {
            send(control(FOCUS,25,source).put((byte)2).putLong(0).put(token).array());
        }
    }

    synchronized long sendEdit(byte[] token, long id, int operation, byte[] data, long source) {
        if (!focusInput || token.length != 16 || id <= 0 || source == 0 || !isCurrent(source) ||
            data.length > TEXT_LIMIT) return 0;
        return send(control(EDIT,25+data.length,source).put(token).putLong(id).put((byte)operation).put(data).array())
            ? sequence : 0;
    }

    boolean hasVirtualInput() { return virtualInput; }

    synchronized void sendKey(int action, int code, int modifiers, long source) {
        if (virtualInput && source != 0 && isCurrent(source)) {
            send(control(KEY, 3, source).put((byte) action).put((byte) code).put((byte) modifiers).array());
        }
    }

    synchronized long sendText(String text, long source) {
        byte[] bytes = boundedText(text);
        if (!virtualInput || source == 0 || !isCurrent(source) || bytes == null) return 0;
        send(control(TEXT, bytes.length, source).put(bytes).array());
        return sequence;
    }

    synchronized long clipboardCommand(int action, String text, long source) {
        byte[] bytes = text == null ? new byte[0] : boundedText(text);
        if (!virtualInput || source == 0 || !isCurrent(source) || bytes == null) return 0;
        send(control(CLIPBOARD, bytes.length + 1, source).put((byte) action).put(bytes).array());
        return sequence;
    }

    private static byte[] boundedText(String text) {
        if (text.isEmpty() || text.length() > TEXT_LIMIT || text.indexOf(0) >= 0) return null;
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        return bytes.length <= TEXT_LIMIT ? bytes : null;
    }

    synchronized long deckAction(byte[] action) {
        if (!(listener instanceof DeckListener) || epoch == 0 || closed || action.length > 148) return 0;
        send(control(DECK_ACTION, action.length, generation).put(action).array());
        return sequence;
    }

    boolean hasProductivity() { return productivity; }

    void productivity(int type, byte[] body) {
        if (productivity && isCurrent(generation) && body.length > 0 && body.length <= 4097) {
            send(control(type, body.length, generation).put(body).array());
        }
    }

    synchronized void requestSources() { send(control(SOURCES, 0, generation).array()); }

    synchronized void selectSource(String id, long source) {
        byte[] value = id.getBytes(StandardCharsets.UTF_8);
        if (isCurrent(source) && value.length >= 1 && value.length <= 72) {
            send(control(SELECT, value.length, source).put(value).array());
        }
    }

    boolean hasReceiverFeatures() { return receiverFeatures; }

    synchronized long action(int code, long source) {
        if (!receiverFeatures || source == 0 || !isCurrent(source)) return 0;
        send(control(ACTION, 1, source).put((byte) code).array());
        return sequence;
    }

    boolean hasReceiverControls() { return receiverControls; }
    int[] hostSample() { return hostSample; }
    int[] receiverSample() { return receiverSample; }

    synchronized void configure(int command, long source) {
        if (receiverControls && isCurrent(source) && (command < 7 || receiverFeatures)) {
            send(control(CONTROL, 1, source).put((byte) command).array());
        }
    }

    void subscribeDiagnostics(boolean enabled) { configure(enabled ? 5 : 6, generation); }

    synchronized void setSound(boolean enabled) {
        sound = enabled;
        if (!enabled) stopAudio();
    }

    synchronized void setVolume(float value) {
        volume = value;
        if (value == 0) stopAudio();
        else if (audio != null) audio.setVolume(value);
    }

    private synchronized void stopAudio() {
        if (audio != null) audio.close();
        audio = null;
    }

    private synchronized void playAudio(byte[] pcm) {
        if (closed || !sound || volume == 0) return;
        if (audio == null) audio = new CastAudio(context, volume);
        audio.offer(pcm);
    }

    private synchronized ByteBuffer control(int type, int size, long source) {
        return ByteBuffer.allocate(25 + size).put((byte) type).putLong(epoch).putLong(source).putLong(++sequence);
    }

    private synchronized boolean send(byte[] message) {
        ArrayBlockingQueue<byte[]> queue = touches;
        if (closed || queue == null) return false;
        if (queue.offer(message)) return true;
        if (message[0] != STATS) closeSocket(socket);
        return false;
    }

    private void run() {
        for (int attempt = 0; attempt < (token == null ? 4 : 1) && !closed; attempt++) {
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
                    break;
                }
            } catch (Incompatible e) {
                if (!closed) listener.ended(this, false, INCOMPATIBLE);
                return;
            } catch (IOException | RuntimeException e) {
                if (closed) return;
                Log.d(TAG, "会话结束: " + e.getClass().getSimpleName());
            } finally {
                touches = null;
                socket = null;
            }
            if (!closed && token == null && attempt < 3) SystemClock.sleep(1400);
        }
        if (!closed) listener.ended(this, token != null, "连接已停止，可手动重连");
    }

    private static final class Incompatible extends IOException {}

    private static boolean supportsSharpMirror() {
        android.media.MediaCodecInfo[] codecs = new android.media.MediaCodecList(
            android.media.MediaCodecList.REGULAR_CODECS).getCodecInfos();
        for (android.media.MediaCodecInfo codec : codecs) {
            if (codec.isEncoder()) continue;
            String name = codec.getName().toLowerCase(java.util.Locale.ROOT);
            if (name.startsWith("omx.google.") || name.startsWith("c2.android.")) continue;
            for (String type : codec.getSupportedTypes()) {
                if ("video/avc".equalsIgnoreCase(type) && codec.getCapabilitiesForType(type)
                    .getVideoCapabilities().areSizeAndRateSupported(1920,1080,20)) return true;
            }
        }
        return false;
    }

    private void receive(Socket next) throws IOException {
        DataInputStream in = new DataInputStream(new BufferedInputStream(next.getInputStream(), 64 * 1024));
        DataOutputStream out = new DataOutputStream(next.getOutputStream());
        boolean deck = listener instanceof DeckListener;
        int kind = deck ? 1 : handoff == null ? 0 : 2;
        int base = CAPABILITIES | RECEIVER_CONTROLS | VIRTUAL_INPUT | RECEIVER_FEATURES | (deck ? 0 : FOCUS_INPUT | (supportsSharpMirror() ? 0x0400 : 0));
        int offered = kind == 0 ? base : base | DECK | (deck ? PRODUCTIVITY : 0);
        ByteBuffer hello = ByteBuffer.allocate(kind == 0 ? 40 : kind == 1 ? 41 : 73)
            .put(("VC2:" + token).getBytes(StandardCharsets.US_ASCII))
            .putShort((short) VERSION).putShort((short) offered);
        if (kind != 0) hello.put((byte) kind);
        if (handoff != null) hello.put(handoff.getBytes(StandardCharsets.US_ASCII));
        write(out, HELLO, hello.array());
        int first = in.read();
        if (first < 0) throw new Incompatible();
        int length = in.readInt();
        if (first == REJECT) {
            if (length != 1) throw new Incompatible();
            int reason = in.readUnsignedByte();
            if (reason == 3 || reason == 4) {
                listener.ended(this, false, reason == 3 ? "应用投屏请求已失效，请返回控制台重试" : "请在 Mac 选择投屏来源，或从控制台启动应用");
                return;
            }
            if (reason != 1) throw new Incompatible();
            throw new IOException("expired credential");
        }
        if (first != OK || length != 20 || in.readUnsignedShort() != VERSION) throw new Incompatible();
        int capabilities = in.readUnsignedShort();
        if ((capabilities & CAPABILITIES) != CAPABILITIES ||
            (capabilities & ~offered) != 0 || (kind != 0 && (capabilities & DECK) == 0)) throw new Incompatible();
        receiverControls = (capabilities & RECEIVER_CONTROLS) != 0;
        virtualInput = (capabilities & VIRTUAL_INPUT) != 0;
        focusInput = (capabilities & FOCUS_INPUT) != 0 && virtualInput;
        receiverFeatures = (capabilities & RECEIVER_FEATURES) != 0;
        sharpMirror = (capabilities & 0x0400) != 0 && receiverFeatures;
        productivity = (capabilities & PRODUCTIVITY) != 0;
        epoch = in.readLong();
        generation = in.readLong();
        if (epoch == 0 || generation <= 0) throw new Incompatible();
        Decoder decoder = null;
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
                        if (touch[0] == STOP) {
                            closeSocket(next);
                            return;
                        }
                    }
                } catch (IOException e) {
                    closeSocket(next);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
            }, "cast-touch");
            synchronized (this) {
                if (closed) return;
                touches = queue;
            }
            sender.start();
            listener.authenticated(this);
            while (!next.isClosed()) {
                int type = in.readUnsignedByte();
                int size = in.readInt();
                if (closed) {
                    try { sender.join(150); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    break;
                }
                if (size < 0 || size > MAX_FRAME) throw new IOException("invalid packet length");
                if (type == HEARTBEAT && size == 0) {
                    send(ByteBuffer.allocate(9).put((byte) HEARTBEAT).putLong(epoch).array());
                    continue;
                }
                if (deck) {
                    DeckListener deckListener = (DeckListener) listener;
                    if (type == DECK_ACTION && size == 17) {
                        long source = in.readLong(), request = in.readLong();
                        int result = in.readUnsignedByte();
                        if (result > 7) throw new IOException("invalid control reply");
                        if (isCurrent(source)) deckListener.deckResult(this, request, result);
                    } else if (productivity && ((type == AGENT && (size == 9 || size == 21)) ||
                               (type == TERMINAL && size >= 9 && size <= 4105))) {
                        long source = in.readLong();
                        byte[] body = new byte[size - 8];
                        in.readFully(body);
                        int status = body[0] & 255;
                        if (type == AGENT ? status > 2 || (status == 0) != (size == 21)
                                          : status > 4 || (status == 1) != (size > 9)) {
                            throw new IOException("invalid productivity reply");
                        }
                        if (isCurrent(source)) deckListener.productivity(this, type, body);
                    } else throw new IOException("unexpected control packet");
                } else if (type == RESET && size >= 8 && size <= 520) {
                    long source = in.readLong();
                    if (source <= generation) throw new IOException("invalid source generation");
                    generation = source;
                    byte[] text = new byte[size - 8];
                    in.readFully(text);
                    if (decoder != null) { decoder.stop(); decoder = null; }
                    stopAudio();
                    hostSample = receiverSample = null;
                    listener.waiting(this, decodeText(text));
                } else if (type == SOURCES && size >= 8 && size <= 96 * 1024 + 8) {
                    long source = in.readLong();
                    byte[] text = new byte[size - 8];
                    in.readFully(text);
                    if (isCurrent(source)) listener.sources(this, source, decodeText(text));
                } else if (type == HOST_STATS && receiverControls && size == 24) {
                    long source = in.readLong();
                    int[] sample = {in.readInt(), in.readInt(), in.readInt(), in.readInt()};
                    if (isCurrent(source) && sample[0] > 0 && sample[1] >= 0 && sample[2] >= 0 &&
                        sample[3] >= 0) hostSample = sample;
                } else if (type == FOCUS_RESULT && focusInput && size == 53) {
                    long session = in.readLong(), source = in.readLong(), request = in.readLong();
                    int status = in.readUnsignedByte();
                    byte[] key = new byte[16];
                    in.readFully(key);
                    int ttl = in.readInt();
                    int[] geometry = {in.readUnsignedShort(),in.readUnsignedShort(),in.readUnsignedShort(),in.readUnsignedShort()};
                    if (status > 4 || ttl < 0 || ttl > 300_000 ||
                        (status == 0 && (ttl == 0 || request == 0))) throw new IOException("invalid focus reply");
                    if (epoch == session && isCurrent(source)) listener.focusResult(this,source,request,status,key,ttl,geometry);
                } else if (type == EDIT_RESULT && focusInput && size == 49) {
                    long session = in.readLong(), source = in.readLong(), request = in.readLong();
                    byte[] key = new byte[16];
                    in.readFully(key);
                    long transaction = in.readLong();
                    int status = in.readUnsignedByte();
                    if (status > 4 || transaction <= 0) throw new IOException("invalid edit reply");
                    if (epoch == session && isCurrent(source)) listener.editResult(this,source,request,status,key,transaction);
                } else if (type == TEXT && virtualInput && size == 17) {
                    long source = in.readLong(), request = in.readLong();
                    int result = in.readUnsignedByte();
                    if (result > 1) throw new IOException("invalid text reply");
                    if (isCurrent(source)) listener.textResult(this, source, request, result == 0);
                } else if (type == CLIPBOARD && virtualInput && size >= 17 && size <= 17 + TEXT_LIMIT) {
                    long source = in.readLong(), request = in.readLong();
                    int status = in.readUnsignedByte();
                    if (status > 2 || (status != 0 && size != 17)) throw new IOException("invalid clipboard reply");
                    byte[] text = new byte[size - 17];
                    in.readFully(text);
                    if (isCurrent(source)) listener.clipboard(this, source, request, status, decodeText(text));
                } else if (type == ACTION && receiverFeatures && size == 17) {
                    long source = in.readLong(), request = in.readLong();
                    int result = in.readUnsignedByte();
                    if (result > 3) throw new IOException("invalid action reply");
                    if (isCurrent(source)) listener.actionResult(this, source, request, result);
                } else if (type == CONGESTION && receiverFeatures && size == 10) {
                    long source = in.readLong();
                    int congested = in.readUnsignedByte(), reduced = in.readUnsignedByte();
                    if (congested > 1 || reduced > 1) throw new IOException("invalid congestion status");
                    if (isCurrent(source)) listener.congestion(this, source, congested == 1, reduced == 1);
                } else if (type == AUDIO && decoder != null && size > 0 && size <= 32 * 1024 && size % 4 == 0) {
                    if (sound) {
                        byte[] pcm = new byte[size];
                        in.readFully(pcm);
                        playAudio(pcm);
                    } else if (in.skipBytes(size) != size) {
                        throw new IOException("truncated audio");
                    }
                } else if (type == CONFIG && size >= 19 && size <= 4104 && decoder == null) {
                    if (in.readLong() != generation) throw new IOException("invalid configuration generation");
                    byte[] data = new byte[size - 8];
                    in.readFully(data);
                    decoder = new Decoder(next, ByteBuffer.wrap(data));
                    decoder.start();
                } else if (type == FRAME && size > 9 && decoder != null) {
                    long pts = in.readLong();
                    int flags = in.readUnsignedByte();
                    if (flags > 1) throw new IOException("invalid AVC frame flags");
                    byte[] frame = new byte[size - 9];
                    in.readFully(frame);
                    if (decoder.ready && decoder.frames.size() >= 9) {
                        throw new IOException("解码队列积压");
                    }
                    decoder.received.incrementAndGet();
                    if (!decoder.frames.offer(new Frame(pts, flags == 1, frame))) {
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
            stopAudio();
            if (decoder != null) decoder.stop();
        }
    }

    private static String decodeText(byte[] value) throws IOException {
        return StandardCharsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(value)).toString();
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
        final int flags;
        final long sourceGeneration = generation;
        final AtomicInteger received = new AtomicInteger();

        Decoder(Socket peer, ByteBuffer config) throws IOException {
            this.peer = peer;
            width = config.getShort() & 65535;
            height = config.getShort() & 65535;
            flags = config.get() & 255;
            int spsBytes = config.getShort() & 65535;
            if ((flags & ~((receiverControls ? 15 : 3) | (receiverFeatures ? 48 : 0))) != 0 || width < 16 || width > (sharpMirror ? 1920 : 1280) || height < 16 || height > (sharpMirror ? 1080 : 800) ||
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
            if (thread.isAlive()) closeSocket(peer);
            if (interrupted) Thread.currentThread().interrupt();
        }

        private void decode() {
            MediaCodec codec = null;
            long started = SystemClock.elapsedRealtime(), statsAt = started;
            int shown = 0, decoded = 0, submitted = 0;
            try {
                codec = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC);
                Log.i(TAG, "AVC " + codec.getName() + " " + width + "x" + height);
                codec.configure(format, surface, null, 0);
                codec.start();
                MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
                Frame frame = null;
                boolean synced = false;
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
                        decoded++;
                        codec.releaseOutputBuffer(output, true);
                        submitted++;
                        if (++shown == 1) {
                            ready = true;
                            Log.i(TAG, "首帧 " + (SystemClock.elapsedRealtime() - started) + " ms");
                            if (isCurrent(sourceGeneration)) {
                                if (focusInput) send(ByteBuffer.allocate(25).put((byte)STATS).putLong(sourceGeneration)
                                    .putInt(1).putInt(1).putInt(1).putInt(1).array());
                                listener.video(CastConnection.this,width,height,flags,sourceGeneration);
                            }
                        }
                    }
                    long now = SystemClock.elapsedRealtime();
                    if (now - statsAt >= 10000) {
                        Log.i(TAG, "提交显示 " + submitted + " 帧 / " + (now - statsAt) + " ms");
                        if (isCurrent(sourceGeneration)) {
                            int[] sample = {(int) (now - statsAt), received.getAndSet(0), decoded, submitted};
                            receiverSample = sample;
                            send(ByteBuffer.allocate(25).put((byte) STATS).putLong(sourceGeneration)
                                .putInt(sample[0]).putInt(sample[1]).putInt(sample[2]).putInt(sample[3]).array());
                        }
                        statsAt = now;
                        decoded = submitted = 0;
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
