package local.aicodeck.pro8.cast;

/** A single scale and origin for the codec surface and its inverse touch mapping. */
final class CastViewport {
    static final int FIT = 0, FILL = 1, ORIGINAL = 2;

    private int areaWidth, areaHeight, offset;
    int width, height, mode = FIT;
    float left, top, scale = 1f;

    void layout(int areaWidth, int areaHeight, int width, int height) {
        if (this.areaWidth == areaWidth && this.areaHeight == areaHeight &&
            this.width == width && this.height == height) return;
        this.areaWidth = areaWidth;
        this.areaHeight = areaHeight;
        this.width = width;
        this.height = height;
        setMode(mode);
    }

    void setMode(int value) {
        mode = value;
        if (width == 0 || height == 0 || areaWidth == 0 || areaHeight == 0) return;
        scale = baseScale();
        left = (areaWidth - width * scale) / 2;
        top = (areaHeight - height * scale) / 2 + fitOffset();
    }

    boolean zoomed() { return scale > baseScale() + 0.0001f; }

    void setDockOffset(int next) {
        if (next == offset) return;
        int old = fitOffset();
        offset = next;
        if (!zoomed()) top += fitOffset() - old;
    }

    private int fitOffset() { return mode == FIT ? offset : 0; }

    void move(float fromX, float fromY, float toX, float toY, float factor) {
        if (width == 0 || height == 0 || areaWidth == 0 || areaHeight == 0) return;
        float base = baseScale();
        float next = Math.max(base, Math.min(3 * base, scale * factor));
        float ratio = next / scale;
        scale = next;
        left = limit(toX - (fromX - left) * ratio, areaWidth, width * scale);
        top = height * scale <= areaHeight
            ? Math.min(areaHeight-height*scale, (areaHeight-height*scale)/2 + fitOffset())
            : limit(toY - (fromY - top) * ratio, areaHeight, height * scale);
    }

    static final class Snapshot {
        final int mode;
        final float zoom, x, y;
        Snapshot(int mode, float zoom, float x, float y) {
            this.mode=mode; this.zoom=zoom; this.x=x; this.y=y;
        }
    }

    Snapshot snapshot() {
        return new Snapshot(mode, scale/baseScale(), x(areaWidth/2f), y(areaHeight/2f));
    }

    void restore(Snapshot snapshot) {
        setMode(snapshot.mode);
        float fromX = left + (width*scale-1)*snapshot.x;
        float fromY = top + (height*scale-1)*snapshot.y;
        move(fromX, fromY, areaWidth/2f, areaHeight/2f, snapshot.zoom);
    }

    void reveal(int[] geometry) {
        if (geometry[2] == 0 || geometry[3] == 0 || !zoomed()) return;
        float px = left+width*scale*(geometry[0]+geometry[2]/2f)/65535f;
        float py = top+height*scale*(geometry[1]+geometry[3]/2f)/65535f;
        if (px < areaWidth*.08f || px > areaWidth*.92f || py < areaHeight*.08f || py > areaHeight*.92f) {
            move(px,py,areaWidth/2f,areaHeight/2f,1);
        }
    }

    boolean contains(float x, float y) {
        return x >= left && x < left + width * scale && y >= top && y < top + height * scale;
    }

    float x(float x) { return clamp((x - left) / Math.max(1, width * scale - 1)); }
    float y(float y) { return clamp((y - top) / Math.max(1, height * scale - 1)); }

    private float baseScale() {
        float x = (float) areaWidth / width, y = (float) areaHeight / height;
        if (mode == ORIGINAL) return 1f;
        return mode == FILL ? Math.max(x, y) : Math.min(x, y);
    }

    private static float limit(float origin, float area, float content) {
        return content <= area ? (area - content) / 2 : Math.max(area - content, Math.min(0, origin));
    }

    private static float clamp(float value) { return Math.max(0f, Math.min(1f, value)); }
}
