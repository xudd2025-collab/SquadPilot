package cn.local.squadpilot;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.Arrays;
import javax.imageio.ImageIO;

/** Run against the first local raid capture and optional independent negative examples. */
public final class CheckBattle {
    private int count, failures;
    private long elapsed;

    private void occluded(BufferedImage src, String name, int x, int y, int w, int h) {
        BufferedImage masked = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = masked.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.setColor(Color.GRAY);
        g.fillRect(x, y, w, h);
        g.dispose();
        check(name + " blocked at x=" + x, masked, BattleHud.UNKNOWN, src.getWidth(), src.getHeight());
    }

    private void check(String name, BufferedImage frame, int expected, int width, int height) {
        double s = Math.min((double)width / frame.getWidth(), (double)height / frame.getHeight());
        int w = (int)Math.round(frame.getWidth() * s), h = (int)Math.round(frame.getHeight() * s);
        int x = (width - w) / 2, y = (height - h) / 2;
        BufferedImage scaled = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = scaled.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(frame, x, y, w, h, null);
        g.dispose();
        int[] rgb = scaled.getRGB(0, 0, width, height, null, 0, width);
        long start = System.nanoTime();
        BattleHud hud = BattleHud.inspect(rgb, width, height);
        elapsed += System.nanoTime() - start;
        count++;
        double distance = Math.hypot(hud.x - x - 91*s, hud.y - y - 202*s);
        if (hud.state != expected || (expected != 0 && distance > 5)) {
            failures++;
            System.out.printf("FAIL %s %dx%d expected %d, got %d (%d,%d)%n",
                    name, width, height, expected, hud.state, hud.x, hud.y);
        }
    }

    public static void main(String[] args) throws Exception {
        CheckBattle tests = new CheckBattle();
        File folder = new File(".local/checks");
        File[] frames = folder.listFiles((dir, name) -> name.matches("raid_f1_[0-9]{3}\\.png"));
        if (frames == null || frames.length == 0) throw new IllegalArgumentException("Missing test frames");
        Arrays.sort(frames);
        for (File file : frames) {
            String name = file.getName();
            int i = Integer.parseInt(name.substring(8, 11));
            int expected = i < 12 || i >= 40 ? 0 : i < 23 ? 1 : 2;
            BufferedImage frame = ImageIO.read(file);
            tests.check(name, frame, expected, 1320, 608);
            if (i == 16 || i == 19 || i == 22 || i == 23 || i == 28 || i == 34) {
                for (int[] size : new int[][]{{1440,663}, {1280,590}, {960,442}, {1360,720}, {960,720}})
                    tests.check(name, frame, expected, size[0], size[1]);
                tests.occluded(frame, name, 56, 154, 72, 86);
                tests.occluded(frame, name, 70, 280, 125, 34);
                if (expected == BattleHud.OFF) tests.occluded(frame, name, 1080, 412, 200, 180);
                else tests.occluded(frame, name, 580, 55, 160, 44);
            }
        }
        for (String path : args) tests.check(path, ImageIO.read(new File(path)), 0, 1440, 663);
        System.out.printf("%d/%d passed, average %.1f ms%n", tests.count - tests.failures, tests.count,
                tests.elapsed / (tests.count * 1e6));
        if (tests.failures > 0) throw new AssertionError(tests.failures + " HUD regressions");
    }
}
