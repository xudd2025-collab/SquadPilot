package cn.local.squadpilot;

/**
 * Player-independent lobby checks, in the coordinates of the input image.
 * No actions are issued here. A masked or unrecognised control must fail closed.
 */
final class RaidLobby {
    final boolean visible, boostSafe, boosted, cost100, sweep, free;
    final int remaining, x, y, checkX, checkY;

    private RaidLobby(Anchor match, Anchor check, boolean marked, int count, boolean cost,
                      boolean sweep, boolean free) {
        visible = match != null;
        x = visible ? match.x : -1;
        y = visible ? match.y : -1;
        checkX = check == null ? -1 : check.x;
        checkY = check == null ? -1 : check.y;
        boostSafe = check != null && !marked;
        boosted = check != null && marked;
        this.sweep = sweep;
        this.free = free;
        cost100 = cost;
        remaining = count;
    }

    private static final RaidLobby NONE = new RaidLobby(null,null,false,-1,false,false,false);

    // Each quartet describes a fill and a contrasting outline relative to the
    // center of a label in reference units. No absolute tap point is stored.
    private static final int[] TITLE = {
        -141,16,230,75, -275,39,-192,49, -213,-65,65,-9, -18,-24,-83,14,
        140,-14,241,-43, 246,32,-233,-54, 26,74,34,94, 144,88,-300,34,
        -73,74,142,98, 257,-43,-79,90, -224,68,146,4, 96,-43,-27,-48,
        286,80,298,78, -72,-25,-219,95, 94,55,-151,-21, -216,-25,91,-58,
        227,91,-225,-98, 230,-14,280,-18
    };
    // Two mutually exclusive primary-button word shapes, plus the free label.
    private static final int[] MATCH = {
        -10,82,99,-77, 60,16,46,-131, -12,30,94,-131, -89,-27,117,-42,
        24,-66,-118,128, -20,-127,56,144, -57,-78,-80,-144, 58,114,-101,73,
        -43,-9,-73,145, -97,-96,118,145, 74,-14,-122,-70, -124,23,104,82,
        18,55,-43,-78, -48,96,-122,-120, 26,-2,122,25, -54,48,-26,-2,
        -52,-118,-27,57, 96,119,-73,-44, 45,-52,35,7, -96,-56,32,64,
        -92,118,-35,105, 105,26,-83,29, -48,140,-128,46, -99,54,59,-99
    };
    private static final int[] SWEEP = {
        -49,28,-110,-131, 63,137,50,-131, 6,-92,98,-131, -40,-69,-87,114,
        91,97,-22,-144, -31,116,74,-89, -87,45,-17,83, 42,68,-17,139,
        -76,-98,121,110, 6,20,-120,85, -85,-48,-33,-97, -24,62,-63,-37,
        21,125,-127,21, -71,-140,23,56, 98,-68,61,110, -103,0,121,-97,
        57,35,-124,-59, -42,-24,123,29, 94,-13,-123,138, 33,-60,73,-1,
        106,40,-21,24, -118,47,70,53, -88,134,25,137, 111,145,-67,-150
    };
    private static final int[] FREE = {
        68,2,-1,-1, -30,3,42,3, -64,4,27,7, -64,-17,42,-13,
        -16,-17,16,-12, 57,-17,-57,9, 11,-15,-35,9, 71,-15,4,15,
        25,-11,46,16, -75,-8,-8,11, -54,-6,30,-5, -10,-4,-67,16,
        36,-2,15,16, 11,-1,-70,-18, 50,4,-35,-18, -14,11,-12,-18,
        34,12,62,-18, 10,13,76,-18, -55,15,-56,-17, -78,17,-46,-7
    };
    private static final int[] REWARD = {
        18,6,-45,17, -35,-8,-41,-19, 70,-7,80,-19, -69,-13,-4,18,
        -13,14,81,18, 49,13,37,-20, 27,-16,-83,19, -78,10,38,19,
        -11,-12,-3,-20, -54,10,-84,-21, 73,14,19,19, 55,-15,-62,-21,
        -34,14,52,-21, 7,16,59,21, 13,-18,-64,19, -52,-13,20,-21,
        -80,-13,-25,21, 30,15,-25,-21
    };
    private static final int[] DENOM = { // "/2"
        5,12,-7,12, 15,-7,-19,-1, 13,13,-3,0, 5,-10,19,4, 9,5,0,-15,
        -11,0,17,-15, -6,-11,-13,-9, -14,8,8,-4, 14,-1,-20,7,
        -17,13,3,2, 11,-12,-9,-16, 2,-6,-21,-11, -9,-6,21,-8
    };
    private static final int[] TWO = {
        -3,11,-8,2, 6,-7,8,6, 3,13,-7,-15, -4,-10,-2,-2, 1,4,8,-15,
        5,-1,10,0, 2,-12,-10,8, -7,-6,-10,16, -7,13,-10,-11,
        9,12,0,-6, -2,8,-1,-17, 7,-11,10,-9, -1,15,-11,-4
    };
    private static final int[] ONE = {
        1,-10,-7,12, 2,-3,-5,-6, 2,4,8,-2, 2,11,-4,1,
        -4,-11,8,5, 2,13,-8,4, 2,-6,7,-9, 2,8,-5,9
    };
    private static final int[] ZERO = {
        -7,-6,0,-4, 7,-5,-1,1, -8,-1,-9,-16, 8,0,8,-16,
        7,5,-10,15, -7,6,8,16, 4,-11,0,6, 5,10,-4,-18, -4,11,1,-18,
        -3,-12,-11,-11, 1,13,-5,17, -6,-9,0,17, -8,2,10,-12, 1,-13,10,12
    };
    private static final int[] TICK = {
        1,8,3,-16, -9,-5,20,17, 13,-3,-16,16, 25,-17,32,32,
        37,-30,-19,2, -16,-12,-12,-21, 7,15,-35,-35, 19,-9,-35,34,
        -5,2,23,3, 9,2,16,-21
    };
    private static final int[] PRICE = {
        -23,-11,-30,-4, 14,-7,-30,9, -11,-6,8,-14, 28,-4,8,14,
        4,0,-15,-15, -22,2,-4,-4, 14,7,20,-3, -10,9,-15,15,
        26,9,30,-15, 0,-11,30,15, 0,11,-32,-16, -22,13,-17,-3,
        23,-13,8,-1, 19,13,-4,5, -28,-12,-3,-17, -12,2,-3,17
    };

    private static final class Anchor {
        int x, y, score;
        float scale;
    }

    static RaidLobby inspect(int[] pixels, int width, int height) {
        if (pixels == null || width <= height || height < 300 || width > pixels.length / height)
            return NONE;
        return new Frame(pixels, width, height).scan();
    }

    private static final class Frame {
        final int[] pixels;
        final int w, h;

        Frame(int[] p, int w, int h) {
            pixels = p;
            this.w = w;
            this.h = h;
        }

        RaidLobby scan() {
            float approx = Math.min(h/1216f, w/2160f);
            Anchor title = search(TITLE, w/12, h/30, w*46/100, h*34/100,
                    approx*.72f, approx*1.19f, 28);
            if (title == null) return NONE;
            float scale = title.scale;
            Anchor match = search(MATCH, w*65/100, h*61/100, w, h,
                    scale*.93f, scale*1.08f, 42);
            Anchor sweep = search(SWEEP, w*65/100, h*61/100, w, h,
                    scale*.93f, scale*1.08f, 42);
            if ((match == null) == (sweep == null)) return NONE;
            Anchor button = sweep == null ? match : sweep;
            // At 0/2 the entire yellow reward/price row is replaced by a red
            // limit message. Check it independently before looking for any actions.
            Anchor end=near(DENOM,button,-690,48,104,44,21);
            if(end!=null && limitBanner(end))
                return new RaidLobby(button,null,false,0,false,sweep!=null,false);
            Anchor reward = near(REWARD, button, -989, 120, 120, 48, 26);
            if (reward == null) return new RaidLobby(button,null,false,-1,false,sweep!=null,false);
            Anchor tick = near(TICK, reward,-137,-4,13,10,17);
            Anchor check = tick != null ? tick : unchecked(reward);
            Anchor denominator = near(DENOM, reward, 295, -73, 28, 15, 21);
            int count = denominator == null ? -1 : count(denominator);
            Anchor price = near(PRICE, reward,285,-1,25,8,28);
            boolean free = sweep != null && near(FREE, reward, -181,-171,32,18,31) != null;
            return new RaidLobby(button,check,tick!=null,count,price!=null,sweep!=null,free);
        }

        private boolean limitBanner(Anchor ref) {
            int segments=0;
            for(int k=0;k<5;k++){
                int left=ref.x+Math.round((-372+80*k)*ref.scale);
                int top=ref.y+Math.round(51*ref.scale);
                int right=left+Math.round(77*ref.scale),bottom=top+Math.round(42*ref.scale);
                if(left<0||top<0||right>w||bottom>h)return false;
                int red=0;
                for(int j=top;j<bottom;j++)for(int i=left;i<right;i++){
                    int pixel=pixels[j*w+i],r=pixel>>16&255,g=pixel>>8&255,b=pixel&255;
                    if(r>115&&r>2*g&&r>2*b)red++;
                }
                if(red>(right-left)*(bottom-top)*.066f)segments++;
            }
            return segments>=4;
        }

        private Anchor near(int[] pattern, Anchor ref, int dx, int dy, int rx, int ry, int threshold) {
            float s = ref.scale;
            return search(pattern,
                    ref.x + Math.round((dx-rx)*s), ref.y + Math.round((dy-ry)*s),
                    ref.x + Math.round((dx+rx)*s), ref.y + Math.round((dy+ry)*s),
                    s*.936f, s*1.07f, threshold);
        }

        private int count(Anchor denominator) {
            Anchor two = near(TWO, denominator, -33, 0, 4, 3, 21);
            Anchor one = near(ONE, denominator, -28, 0, 3, 3, 14);
            Anchor zero = near(ZERO, denominator, -33, 0, 4, 3, 24);
            int found = (one == null ? 0 : 1) + (two == null ? 0 : 1) + (zero == null ? 0 : 1);
            if (found != 1) return -1;
            return two != null ? 2 : one != null ? 1 : 0;
        }

        private Anchor search(int[] pattern, int left, int top, int right, int bottom,
                              float lo, float hi, int threshold) {
            Anchor best = new Anchor();
            int[] offsets = new int[pattern.length/2];
            for (float s = lo; s <= hi; s *= 1.018f) {
                int dx = 0, dy = 0;
                for (int k = 0; k < offsets.length; k++) {
                    int x = Math.round(s * pattern[2*k]), y = Math.round(s * pattern[2*k+1]);
                    dx = Math.max(dx, Math.abs(x));
                    dy = Math.max(dy, Math.abs(y));
                    offsets[k] = x + y*w;
                }
                int step = pattern == TITLE || pattern == MATCH || pattern == SWEEP ? Math.max(1,Math.round(s*5)) : 1;
                int endX = Math.min(right,w-1-dx), endY = Math.min(bottom,h-1-dy);
                for (int y = Math.max(top,dy); y <= endY; y += step) {
                    for (int x = Math.max(left,dx); x <= endX; x += step) {
                        int origin = x + y*w;
                        if (!fill(pixels[origin + offsets[0]], pattern)) continue;
                        int score = 1;
                        for (int i = 1; i < offsets.length; i++) {
                            int p = pixels[origin + offsets[i]];
                            if ((i & 1) == 0 ? fill(p,pattern) : outline(p,pattern)) score++;
                            if (score + offsets.length - i - 1 < Math.max(threshold,best.score+1)) break;
                        }
                        if (score >= threshold && score > best.score) {
                            best.score = score;
                            best.scale = s;
                            best.x = x;
                            best.y = y;
                        }
                    }
                }
            }
            return best.score == 0 ? null : best;
        }

        private static boolean fill(int p, int[] pattern) {
            int r = p>>16 & 255, g = p>>8 & 255, b = p & 255;
            if (pattern == TITLE) return r>202 && g>=60 && g<226 && b<107 && g-b>40;
            if (pattern == MATCH || pattern == SWEEP) return r>172 && g>=118 && r-b>53;
            if (pattern == FREE) return r>156 && g>131;
            if (pattern == TICK) return g>145 && g-r>47 && g-b>24;
            if (pattern == PRICE) return r>148 && g>145 && b>140;
            return r>143 && g>107 && r-b>81;
        }

        private static boolean outline(int p, int[] pattern) {
            int r = p>>16 & 255, g = p>>8 & 255, b = p & 255;
            if (pattern == TITLE) return r>57 && r<174 && g<58 && b<46;
            if (pattern == MATCH || pattern == SWEEP) return r<123 && g<79 && b<77;
            return r<90 && g<84 && b<77;
        }

        private Anchor unchecked(Anchor reward) {
            float s = reward.scale;
            int x = reward.x - Math.round(137*s), y = reward.y - Math.round(4*s);
            int tolerance = Math.round(10*s);
            for (int j = -tolerance; j <= tolerance; j++) {
                for (int i = -tolerance; i <= tolerance; i++) {
                    if (emptyBox(x+i,y+j,s)) {
                        Anchor found = new Anchor();
                        found.x = x+i;
                        found.y = y+j;
                        return found;
                    }
                }
            }
            return null;
        }

        private boolean emptyBox(int x,int y,float s) {
            // Require an intact frame and the quiet brown interior of the empty checkbox.
            int radius = Math.round(30*s);
            if (x-radius-1 < 0 || x+radius+1 >= w || y-radius-1 < 0 || y+radius+1 >= h)
                return false;
            int inner = Math.round(20*s);
            int edges = 0, seen = 0, n = inner*2+1;
            for (int side = 0; side < 4; side++) {
                int hits = 0;
                for (int t = -inner; t <= inner; t++) {
                    for (int d = radius-1; d <= radius+1; d++) {
                        int i = side<2 ? t : side==2 ? -d : d;
                        int j = side<2 ? (side==0 ? -d : d) : t;
                        int p = pixels[(y+j)*w + x+i];
                        int r = p>>16 & 255, g = p>>8 & 255, b = p & 255;
                        if (r>=69 && r<=185 && g>=63 && g<=175 && b>=42 && r-b>=7 && r-b<67) {
                            hits++;
                            break;
                        }
                    }
                }
                if (hits*2 >= n) edges++;
                seen += hits;
            }
            if (edges<3 || seen < n*2.6f) return false;
            for (int j=-inner; j<=inner; j++) {
                for (int i=-inner; i<=inner; i++) {
                    int p = pixels[(y+j)*w + x+i];
                    int r = p>>16 & 255, g = p>>8 & 255, b = p & 255;
                    if (r<28 || r>64 || g<27 || g>63 || b<18 || b>55 || Math.abs(r-g)>10)
                        return false;
                }
            }
            return true;
        }
    }
}
