package local.aicodeck.pro8.cast;

public final class CastViewportTest {
    public static void main(String[] args) {
        CastViewport viewport = new CastViewport();
        viewport.layout(1280, 800, 960, 540);
        near(viewport.left, 0);
        near(viewport.top, 40);
        check(!viewport.contains(640, 20), "fit black band");
        check(viewport.contains(0, 40) && viewport.contains(1279, 759), "fit corners");
        near(viewport.x(0), 0);
        near(viewport.y(759), 1);

        viewport.setMode(CastViewport.FILL);
        near(viewport.top, 0);
        check(viewport.left < 0 && viewport.contains(0, 799), "fill clips horizontally");
        check(viewport.x(0) > 0 && viewport.x(1279) < 1, "fill inverse includes crop offset");

        viewport.setMode(CastViewport.ORIGINAL);
        near(viewport.scale, 1);
        near(viewport.left, 160);
        near(viewport.top, 130);
        check(!viewport.contains(159, 130), "original black band");
        float beforeX = viewport.x(640), beforeY = viewport.y(400);
        viewport.move(640, 400, 640, 400, 2);
        near(viewport.x(640), beforeX);
        near(viewport.y(400), beforeY);
        viewport.move(640, 400, 20_000, 400, 1);
        near(viewport.left, 0);
        viewport.move(640, 400, -20_000, 400, 1);
        near(viewport.left, 1280 - 960 * viewport.scale);
        viewport.setMode(CastViewport.FIT);
        near(viewport.top, 40);
        viewport.layout(800, 480, 960, 540);
        near(viewport.left, 0);
        near(viewport.top, 15);
    }

    private static void near(float measured, float expected) {
        check(Math.abs(measured - expected) < 0.001f, measured + " != " + expected);
    }

    private static void check(boolean passes, String reason) {
        if (!passes) throw new AssertionError(reason);
    }
}
