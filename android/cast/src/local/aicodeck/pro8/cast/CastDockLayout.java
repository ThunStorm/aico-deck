package local.aicodeck.pro8.cast;

/** Computes hit bounds in the root coordinate space. Video retains its maximum FIT size. */
final class CastDockLayout {
    static final int AUTO = 0, TOP = 1, SIDE = 2;

    final int x, y, videoOffset;
    final boolean vertical, inBlack;

    private CastDockLayout(int x, int y, boolean vertical, boolean inBlack, int videoOffset) {
        this.x = x;
        this.y = y;
        this.vertical = vertical;
        this.inBlack = inBlack;
        this.videoOffset = videoOffset;
    }

    static int topInset(boolean fullscreen, int windowInset, int cutoutInset) {
        return Math.max(cutoutInset, fullscreen ? 0 : windowInset);
    }

    CastDockLayout relocate(int requestedX, int requestedY, int width, int height, int safeTop,
                            int safeBottom, int safeSide, int margin, int keyWidth, int keyHeight, int keys) {
        if (inBlack) return this;
        int left = safeSide + margin, top = safeTop + margin;
        int right = width - left - keyWidth * (vertical ? 1 : keys);
        int bottom = height - safeBottom - margin - keyHeight * (vertical ? keys : 1);
        return new CastDockLayout(Math.max(left, Math.min(right, requestedX)),
            Math.max(top, Math.min(bottom, requestedY)), vertical, false, 0);
    }

    static CastDockLayout fit(int width, int height, int pictureW, int pictureH,
                              int safeTop, int safeBottom, int safeSide, int margin,
                              int keyWidth, int keyHeight, int keys, int policy, boolean ime) {
        int halfWidth = (width - pictureW) / 2;
        int halfHeight = (height - pictureH) / 2;
        int row = keys * keyWidth, column = keys * keyHeight;
        int topNeed = safeTop + keyHeight + 2 * margin;
        int shift = Math.max(0, topNeed - halfHeight);
        boolean rowFits = row + 2 * (safeSide + margin) <= width && topNeed <= height - safeBottom;
        boolean spread = !ime && halfHeight > 0 && halfWidth == 0 &&
            height - pictureH - halfHeight - shift >= safeBottom;
        if (policy != SIDE && rowFits && (halfHeight >= topNeed || spread)) {
            int y = safeTop + (halfHeight + shift - safeTop - keyHeight) / 2;
            return new CastDockLayout((width - row) / 2, y, false, true, shift);
        }
        if (policy == TOP && rowFits) {
            return new CastDockLayout((width - row) / 2, safeTop + margin, false, false, 0);
        }
        boolean sideBlack = halfWidth >= safeSide + keyWidth + 2 * margin;
        if ((sideBlack || policy == SIDE) && column + 2 * margin <= height - safeTop - safeBottom) {
            int right = width - safeSide - keyWidth;
            int x = sideBlack ? (width - halfWidth + right) / 2 : right - margin;
            int y = Math.max(safeTop + margin, Math.min((height - column) / 2,
                height - safeBottom - column - margin));
            return new CastDockLayout(x, y, true, sideBlack, 0);
        }
        int y = policy == SIDE ? height - safeBottom - keyHeight - margin : safeTop + margin;
        return new CastDockLayout(Math.max(safeSide, width - safeSide - row - margin),
            Math.max(safeTop, y), false, false, 0);
    }
}
