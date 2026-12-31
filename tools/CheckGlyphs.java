package cn.local.squadpilot;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.FileInputStream;
import java.io.IOException;
import java.util.Random;
import javax.imageio.ImageIO;

/**
 * Run from SquadPilot with a JDK. No Android device or external Java dependencies.
 * javac -d .local/pc app/src/main/java/cn/local/squadpilot/GlyphFinder.java tools/CheckGlyphs.java
 * java -cp .local/pc cn.local.squadpilot.CheckGlyphs
 * Optional arguments, in order: village2.png main1.png after.png
 */
public class CheckGlyphs {
    private static final int WIDTH = 2640, HEIGHT = 1216;
    private static final Point LABEL = new Point(1889, 441);
    private static final int[][] CASES = {
        // Screen width/height, new label center in reference pixels.
        {1440, 663, 725, 170}, {1280, 590, 1150, 782}, {960, 442, 2300, 442},
        {1360, 760, 780, 965}, {1200, 900, 2080, 830}, {1470, 650, 400, 745}
    };
    private final GlyphFinder finder;
    private int tests, failures;
    private double worstError, elapsedMs;

    private CheckGlyphs() throws IOException {
        finder = new GlyphFinder(new FileInputStream("app/src/main/assets/probes.csv"));
    }

    private static BufferedImage read(String path) throws IOException {
        BufferedImage src = ImageIO.read(new File(path));
        if (src == null || src.getWidth() != WIDTH || src.getHeight() != HEIGHT)
            throw new IOException("Expected a 2640x1216 RGB reference frame at " + path);
        return src;
    }

    private static BufferedImage canvas(int w, int h) {
        return new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
    }

    private static BufferedImage paste(BufferedImage background, BufferedImage label, Point at) {
        BufferedImage frame = canvas(WIDTH, HEIGHT);
        Graphics2D g = frame.createGraphics();
        g.drawImage(background, 0, 0, null);
        g.drawImage(label, at.x - label.getWidth()/2, at.y - label.getHeight()/2, null);
        g.dispose();
        return frame;
    }

    private static BufferedImage scale(BufferedImage src, int width, int height, Rectangle area) {
        BufferedImage dst = canvas(width, height);
        Graphics2D g = dst.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, area.x, area.y, area.width, area.height, null);
        g.dispose();
        return dst;
    }

    private void check(String name, BufferedImage src, int width, int height,
                       Point target, boolean village, boolean ambiguous, boolean noisy) {
        // Letterbox first. Then use the same analysis size cap as PilotService.
        double fit = Math.min((double) width/WIDTH, (double) height/HEIGHT);
        int dw = (int)Math.round(WIDTH*fit), dh = (int)Math.round(HEIGHT*fit);
        Rectangle area = new Rectangle((width-dw)/2, (height-dh)/2, dw, dh);
        BufferedImage frame = scale(src, width, height, area);
        float ratio = Math.min(1f, Math.min(1440f/width, 720f/height));
        int w = Math.round(width*ratio), h = Math.round(height*ratio);
        if (ratio < 1) frame = scale(frame, w, h, new Rectangle(0, 0, w, h));
        int[] pixels = frame.getRGB(0, 0, w, h, null, 0, w);
        if (noisy) {
            Random random = new Random(20261229);
            for (int i = 0; i < pixels.length; i++)
                if (random.nextInt(100) == 0) pixels[i] ^= 0xffffff;
        }

        long start = System.nanoTime();
        GlyphFinder.Result result = finder.find(pixels,w,h);
        elapsedMs += (System.nanoTime()-start) / 1e6;
        GlyphFinder.Hit hit = result.raid;
        boolean ok = result.village() == village && result.ambiguous == ambiguous
                && (hit != null) == (target != null || ambiguous);
        double error = Double.NaN;
        if (target != null && hit != null) {
            double x = area.x + target.x * (double)dw / WIDTH;
            double y = area.y + target.y * (double)dh / HEIGHT;
            double cx = (Math.round(hit.x/ratio) + Math.round((hit.x+hit.w)/ratio)) / 2.0;
            double cy = (Math.round(hit.y/ratio) + Math.round((hit.y+hit.h)/ratio)) / 2.0;
            error = Point.distance(cx, cy, x, y);
            worstError = Math.max(worstError, error);
            ok &= error <= 4;
        }

        tests++;
        if (!ok) {
            failures++;
            System.err.printf("FAIL %dx%d %s raid=%s village=%b ambiguous=%b error=%.2f px%n",
                    width, height, name, hit, result.village(), result.ambiguous, error);
        }
    }

    private void run(String[] paths) throws IOException {
        BufferedImage village = read(paths[0]), main = read(paths[1]), after = read(paths[2]);
        BufferedImage label = village.getSubimage(LABEL.x-32, LABEL.y-116, 64, 232);
        BufferedImage plain = canvas(WIDTH, HEIGHT);
        for (int[] row : CASES) {
            int w = row[0], h = row[1], before = failures, count = tests;
            Point moved = new Point(row[2], row[3]);
            check("village2", village, w, h, LABEL, true, false, false);
            check("main1", main, w, h, null, true, false, false);
            check("after", after, w, h, null, false, false, false);
            check("moved", paste(main, label, moved), w, h, moved, true, false, false);
            check("duplicate", paste(village, label, moved), w, h, null, true, true, false);
            check("isolated", paste(plain, label, moved), w, h, moved, false, false, false);
            check("1% noise", village, w, h, LABEL, true, false, true);
            check("blank", plain, w, h, null, false, false, false);
            System.out.printf("%dx%d %d/%d passed%n", w, h, tests-count-(failures-before), tests-count);
        }
        System.out.printf("%d/%d passed. Maximum center error %.2f px. Mean find time %.1f ms.%n",
                tests-failures, tests, worstError, elapsedMs/tests);
        if (failures > 0) throw new AssertionError(failures + " GlyphFinder regressions");
    }

    public static void main(String[] args) throws IOException {
        if (args.length == 0) args = new String[]{
            ".local/checks/village2.png", ".local/checks/main1.png", ".local/checks/after.png"};
        if (args.length != 3) throw new IllegalArgumentException("Expected village2.png main1.png after.png");
        new CheckGlyphs().run(args);
    }
}
