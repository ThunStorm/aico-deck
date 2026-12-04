package local.aicodeck.pro8.cast;

/** A four-contact gesture is evaluated once, with a common direction and limited drift. */
final class CastFourFinger {
    private final float[] startX = new float[4], startY = new float[4];
    private boolean ready, ended;

    void begin(float[] x, float[] y) {
        System.arraycopy(x,0,startX,0,4);
        System.arraycopy(y,0,startY,0,4);
        ready=true;
        ended=false;
    }

    int move(float[] x, float[] y, float distance) {
        if (!ready || ended) return 0;
        float average=0;
        for (int i=0;i<4;i++) average+=x[i]-startX[i];
        average/=4;
        if (Math.abs(average)<distance) return 0;
        int direction=average>0?1:-1;
        for (int i=0;i<4;i++) {
            float horizontal=(x[i]-startX[i])*direction;
            if (horizontal<distance*.65f || Math.abs(y[i]-startY[i])>horizontal*.55f) return 0;
        }
        ended=true;
        return direction;
    }

    void end() { ready=false; ended=true; }
}
