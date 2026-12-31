package cn.local.squadpilot;

/** Read the raid battle overlay from a single ARGB frame, without performing input. */
final class BattleHud {
    static final int UNKNOWN = 0, OFF = 1, ON = 2;
    final int state, x, y;

    private BattleHud(int state, int x, int y) {
        this.state = state;
        this.x = x;
        this.y = y;
    }

    private static final BattleHud NONE = new BattleHud(UNKNOWN, -1, -1);

    // Sparse white-stroke / black-outline pairs relative to each caption, in
    // reference pixels. Only stable strokes shared by bright and dark scenes.
    private static final int[] AUTO = {
        -15,-1,-13,-3,-6,-1,-3,-3,15,-2,10,-5,3,-1,5,-4,-15,6,-11,5,
        2,5,6,6,-11,-5,-7,-7,-7,6,-7,8,9,6,11,7,12,-7,10,-8,
        14,5,13,3,-10,2,-11,1,3,-6,0,-5,11,1,9,1,-5,-5,-4,-7,
        7,-2,8,-4,6,3,8,2,7,-7,5,-4
    };
    private static final int[] DAMAGE = {
        -9,-6,-12,-8,-9,1,-4,-1,8,0,9,3,-24,0,-27,3,4,5,1,4,
        19,5,16,2,25,-1,28,3,-31,-3,-32,1,19,-2,16,-3,-30,5,-28,8,
        11,6,13,7,-3,-5,0,-5,-24,-6,-22,-8,-15,-5,-17,-2,7,-6,10,-7,
        25,5,26,8,-12,6,-10,9,-21,5,-18,3,25,-7,27,-8,-6,6,-3,5,
        13,-4,14,-6,-15,1,-17,0,30,6,32,6,30,-3,31,-2
    };
    private static final int[] RUNNING = {
        -46,-1,-44,1,-36,-1,-38,-3,42,2,45,-1,24,3,27,5,6,5,9,5,
        5,-3,2,-5,-26,-1,-28,-4,-13,-2,-14,-5,-4,0,-4,5,-37,7,-40,5,
        18,-6,19,-4,-20,7,-17,7,37,-4,39,-6,-42,-8,-44,-9,49,-4,45,-7,
        -46,7,-44,5,16,3,15,1,-4,-8,-6,-7,-28,6,-27,8,25,-8,27,-7,
        -1,8,0,9,-22,-7,-20,-5,42,8,44,9,42,-9,40,-10,-14,4,-9,5,
        4,-9,7,-9,-16,-9,-15,-10,24,8,22,9,-7,8,-8,9,36,2,35,4
    };

    private static final class Match {
        int x, y, score;
        float scale;
    }

    static BattleHud inspect(int[] pixels, int width, int height) {
        if (pixels == null || width <= height || height < 300 || width > pixels.length / height) return NONE;
        float fit = Math.min(height / 608f, width / 1060f);
        Match damage = find(pixels, width, height, DAMAGE, width / 22, height / 3,
                width / 3, height * 2 / 3, fit * .65f, fit * 1.22f);
        if (damage.score < 85) return NONE;

        float s = damage.scale;
        Match auto = find(pixels, width, height, AUTO,
                damage.x - Math.round(92*s), damage.y - Math.round(118*s),
                damage.x - Math.round(8*s), damage.y - Math.round(34*s), s * .89f, s * 1.12f);
        if (auto.score < 70) return NONE;

        // The star rotates. Locate its fixed caption and derive the button center.
        int x = auto.x, y = auto.y - Math.round(25*s);
        if (y < 0) return NONE;
        Match running = find(pixels, width, height, RUNNING, width * 2 / 5, height / 20,
                width * 3 / 5, height / 3, s * .89f, s * 1.12f);
        if (running.score >= 80) return new BattleHud(ON, x, y);

        // Never infer OFF from missing text alone. In manual mode the golden
        // attack button and its black bezel must both be visible.
        if (running.score >= 55 || !attackVisible(pixels, width, height, s)) return NONE;
        return new BattleHud(OFF, x, y);
    }

    private static Match find(int[] pixels, int width, int height, int[] probes,
                              int x0, int y0, int x1, int y1, float low, float high) {
        Match best = new Match();
        int[] offsets = new int[probes.length / 2];
        int count = probes.length / 4;
        // Search nearby scales because the game HUD can be smaller than the full viewport.
        for (float scale = Math.max(.48f, low); scale <= high; scale += .022f) {
            int dx = 0, dy = 0;
            for (int i = 0; i < probes.length; i += 2) {
                int px = Math.round(probes[i] * scale), py = Math.round(probes[i + 1] * scale);
                dx = Math.max(dx, Math.abs(px));
                dy = Math.max(dy, Math.abs(py));
                offsets[i / 2] = py * width + px;
            }
            int right = Math.min(x1, width - dx), bottom = Math.min(y1, height - dy);
            for (int y = Math.max(y0, dy); y < bottom; y++) {
                int row = y * width;
                for (int x = Math.max(x0, dx); x < right; x++) {
                    int i = row + x;
                    int first = pixels[i + offsets[0]] >> 8 & 255;
                    if (first < 104 || first - (pixels[i + offsets[1]] >> 8 & 255) < 42) continue;
                    int sum = 0, good = 0;
                    for (int j = 0; j < offsets.length; j += 2) {
                        int light = pixels[i + offsets[j]] >> 8 & 255;
                        int dark = pixels[i + offsets[j + 1]] >> 8 & 255;
                        sum += light - dark;
                        if (light >= 110 && light - dark >= 48) good++;
                        if (j == 8 && good < 3) break;
                    }
                    if (good * 3 < count * 2 || sum <= best.score * count) continue;
                    best.score = sum / count;
                    best.scale = scale;
                    best.x = x;
                    best.y = y;
                }
            }
        }
        return best;
    }

    private static final int[] GOLD = {
        -15,-11, 3,-11, -23,7, -11,8, -24,21, -8,27, 4,23, 9,3, 13,-27, 23,-10, 26,6, 17,23
    };
    private static final int[] BEZEL = {
        0,-60, 30,-52, 42,-42, 53,-28, 60,0, 52,29, 42,42, 30,52,
        0,59, -29,52, -42,42, -52,29, -57,0, -52,-29, -42,-42, -29,-52
    };

    private static boolean attackVisible(int[] pixels, int width, int height, float s) {
        for (float scale = s * .86f; scale < s * 1.16f; scale += s * .025f) {
            int border = Math.round(61 * scale);
            int[] gold = offsets(GOLD, scale, width), rim = offsets(BEZEL, scale, width);
            for (int y = Math.max(height * 3 / 5, border); y < height - border; y += 2) {
                for (int x = Math.max(width * 2 / 3, border); x < width - border; x += 2) {
                    int base = y * width + x, n = 0;
                    if (!golden(pixels[base + gold[0]])) continue;
                    for (int i : gold) if (golden(pixels[base + i])) n++;
                    if (n < 10) continue;
                    int dark = 0;
                    for (int i : rim) if ((pixels[base + i] >> 8 & 255) < 80) dark++;
                    if (dark >= 14) return true;
                }
            }
        }
        return false;
    }

    private static boolean golden(int c) {
        int r = c >> 16 & 255, g = c >> 8 & 255, b = c & 255;
        return r >= 155 && g >= 122 && r - g >= 10 && r - g < 80 && g - b >= 60;
    }

    private static int[] offsets(int[] coords, float scale, int width) {
        int[] result = new int[coords.length / 2];
        for (int i = 0; i < coords.length; i += 2) {
            result[i / 2] = Math.round(coords[i] * scale) + Math.round(coords[i + 1] * scale) * width;
        }
        return result;
    }
}
