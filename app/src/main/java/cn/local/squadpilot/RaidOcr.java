package cn.local.squadpilot;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.Rect;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import com.google.android.gms.tasks.Tasks;
import com.google.mlkit.vision.common.InputImage;
import com.google.mlkit.vision.text.Text;
import com.google.mlkit.vision.text.TextRecognition;
import com.google.mlkit.vision.text.TextRecognizer;
import com.google.mlkit.vision.text.chinese.ChineseTextRecognizerOptions;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.regex.Pattern;

/** Offline, exact-label search. All returned coordinates refer to the source bitmap. */
public final class RaidOcr implements AutoCloseable {
    public interface Callback { void done(Rect box, String note); }

    private String target; // Only accessed by worker.
    private static final Pattern SEPARATORS = Pattern.compile("[\\s\\p{P}\\p{Z}]");
    private final ExecutorService worker = Executors.newSingleThreadExecutor();
    private final Handler main = new Handler(Looper.getMainLooper());
    private TextRecognizer recognizer; // Only accessed by worker.
    private boolean busy;

    /** Caller owns frame and can recycle it once done() runs on the main thread. */
    public synchronized void find(Bitmap frame, String label, Callback callback) {
        if (worker.isShutdown() || busy) {
            String reason = worker.isShutdown() ? "识别已停止" : "正在识别，请稍候";
            main.post(() -> callback.done(null, reason));
            return;
        }
        busy = true;
        worker.execute(() -> {
            try {
                if (recognizer == null) {
                    recognizer = TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                }
                target = label;
                List<Rect> hits = search(frame);
                if (hits.size() == 1) complete(callback, hits.get(0), "已定位" + target);
                else complete(callback, null, hits.isEmpty()
                        ? "未找到" + target + "，请让入口完整显示" : "发现多个同名位置，已停止");
            } catch (Exception | LinkageError | OutOfMemoryError e) {
                Log.w("RaidOcr", "Local recognition failed", e);
                complete(callback, null, "文字识别失败，请重试");
            }
        });
    }

    synchronized void realmReady(Bitmap frame,java.util.function.Consumer<Rect> callback){
        if(worker.isShutdown()||busy){main.post(()->callback.accept(null));return;}
        busy=true;
        worker.execute(()->{
            Rect hit=null;
            int x=frame.getWidth()*84/100,y=frame.getHeight()*69/100;
            Bitmap crop=null;
            try{
                crop=Bitmap.createBitmap(frame,x,y,frame.getWidth()-x,frame.getHeight()-y);
                if(recognizer==null)recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                Text t=Tasks.await(recognizer.process(InputImage.fromBitmap(crop,0)));
                if(t.getText().replaceAll("\\s","").equals("准备"))hit=new Rect(x,y,frame.getWidth(),frame.getHeight());
            }catch(Exception|OutOfMemoryError e){Log.w("RaidOcr","Ready unavailable",e);}
            finally{if(crop!=null)crop.recycle();}
            Rect result=hit;
            synchronized(RaidOcr.this){busy=false;}
            main.post(()->callback.accept(result));
        });
    }
    /** Read a potential modal only after a confirmed Wealth battle has gone dark. */
    synchronized void offer(Bitmap frame, int[] pixels, int w, int h,
                            java.util.function.Consumer<WealthOffer> callback) {
        if (worker.isShutdown() || busy) {
            main.post(() -> callback.accept(null));
            return;
        }
        busy=true;
        worker.execute(() -> {
            WealthOffer offer=null;
            try {
                if (recognizer==null)
                    recognizer=TextRecognition.getClient(new ChineseTextRecognizerOptions.Builder().build());
                Text result=Tasks.await(recognizer.process(InputImage.fromBitmap(frame,0)));
                List<WealthOffer.Line> lines=new ArrayList<>();
                for(Text.TextBlock block:result.getTextBlocks())for(Text.Line line:block.getLines()){
                    Rect b=line.getBoundingBox();
                    if(b!=null)lines.add(new WealthOffer.Line(line.getText(),b.left,b.top,b.right,b.bottom));
                }
                offer=WealthOffer.inspect(lines,pixels,w,h);
            } catch (Exception | LinkageError | OutOfMemoryError e) {
                Log.w("RaidOcr","Offer not confirmed",e);
            }
            WealthOffer found=offer;
            synchronized(RaidOcr.this){busy=false;}
            main.post(() -> callback.accept(worker.isShutdown()?null:found));
        });
    }

    private synchronized void complete(Callback callback, Rect box, String note) {
        busy = false;
        main.post(() -> {
            if (worker.isShutdown()) callback.done(null, "识别已停止");
            else callback.done(box, note);
        });
    }

    @Override public synchronized void close() {
        if (worker.isShutdown()) return;
        worker.execute(() -> {
            if (recognizer != null) recognizer.close();
        });
        worker.shutdown();
    }

    private List<Rect> search(Bitmap frame) throws Exception {
        Bitmap src = frame.getConfig() == Bitmap.Config.HARDWARE
                ? frame.copy(Bitmap.Config.ARGB_8888, false) : frame;
        List<Rect> hits = new ArrayList<>();
        try {
            int w = src.getWidth(), h = src.getHeight();
            float scale = Math.min(720f / Math.min(w, h), 1920f / Math.max(w, h));
            Bitmap view = Bitmap.createScaledBitmap(src, Math.round(w * scale), Math.round(h * scale), true);
            try {
                float sx = w / (float) view.getWidth(), sy = h / (float) view.getHeight();
                List<Rect> columns = columns(view);
                for (Rect box : columns) {
                    box.set(Math.round(box.left * sx), Math.round(box.top * sy),
                            Math.round(box.right * sx), Math.round(box.bottom * sy));
                }
                if (!columns.isEmpty() && columns.size() <= 12) {
                    readColumns(src, columns, hits);
                }
                // A new skin may not use white ink. Only accept vertical menu labels,
                // never the same words in a message, announcement, or dialog title.
                if (hits.isEmpty() && !worker.isShutdown()) {
                    for (Rect box : recognize(view)) {
                        if (!isColumn(box, Math.min(view.getWidth(), view.getHeight()))) continue;
                        addDistinct(hits, new Rect(Math.round(box.left * sx), Math.round(box.top * sy),
                                Math.round(box.right * sx), Math.round(box.bottom * sy)));
                    }
                }
            } finally {
                if (view != src) view.recycle();
            }
            return hits;
        } finally {
            if (src != frame && src != null) src.recycle();
        }
    }

    private boolean isColumn(Rect box, int shortSide) {
        float aspect = target.length()==3 ? 2.15f : 3.15f;
        return box.height() >= shortSide * .095f && box.height() <= shortSide * .24f &&
                box.height() >= box.width() * aspect && box.height() <= box.width() * 5.8f;
    }

    // Connect light strokes bordered by dark pixels. A taller vertical radius
    // bridges the inter-character gaps without merging the adjacent red badge.
    private List<Rect> columns(Bitmap view) {
        int w = view.getWidth(), h = view.getHeight(), shortSide = Math.min(w, h);
        int step = Math.max(2, Math.round(shortSide / 240f));
        int cols = (w + step - 1) / step, rows = (h + step - 1) / step;
        Rect[] grid = new Rect[cols * rows];
        int[] rgb = new int[w * h];
        view.getPixels(rgb, 0, w, 0, 0, w, h);
        for (int y = step; y < h - step; y++) {
            for (int x = step; x < w - step; x++) {
                int i = y * w + x;
                int v = rgb[i], r = v >> 16 & 255, g = v >> 8 & 255, b = v & 255;
                if (r < 170 || g < 170 || b < 170 || Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) > 60) continue;
                if (!dark(rgb[i - step]) && !dark(rgb[i + step]) &&
                        !dark(rgb[i - w * step]) && !dark(rgb[i + w * step])) continue;
                int cell = y / step * cols + x / step;
                if (grid[cell] == null) grid[cell] = new Rect(x, y, x + 1, y + 1);
                else grid[cell].union(x, y, x + 1, y + 1);
            }
        }
        List<Rect> columns = new ArrayList<>();
        int[] queue = new int[grid.length];
        for (int i = 0; i < grid.length; i++) {
            if (grid[i] == null) continue;
            int length = 1;
            queue[0] = i;
            Rect box = grid[i];
            grid[i] = null;
            for (int head = 0; head < length; head++) {
                int cy = queue[head] / cols, cx = queue[head] % cols;
                for (int y = Math.max(cy - 3, 0); y <= Math.min(cy + 3, rows - 1); y++) {
                    for (int x = Math.max(cx - 1, 0); x <= Math.min(cx + 1, cols - 1); x++) {
                        int k = y * cols + x;
                        if (grid[k] == null) continue;
                        box.union(grid[k]);
                        grid[k] = null;
                        queue[length++] = k;
                    }
                }
            }
            if (isColumn(box, shortSide)) columns.add(box);
        }
        return columns;
    }

    private static boolean dark(int c) {
        return (c & 255) < 70 && (c >> 8 & 255) < 70 && (c >> 16 & 255) < 70;
    }

    // One small OCR request for all columns and views. Every row maps to its
    // original column, regardless of device aspect ratio or map scroll offset.
    private void readColumns(Bitmap src, List<Rect> columns, List<Rect> hits) throws Exception {
        final int row = 96, views = 3, width = 304;
        Bitmap sheet = Bitmap.createBitmap(width, row * views * columns.size(), Bitmap.Config.ARGB_8888);
        try {
            sheet.eraseColor(0xffffffff);
            Canvas canvas = new Canvas(sheet);
            Paint original = new Paint(Paint.FILTER_BITMAP_FLAG);
            Paint ink = new Paint(Paint.FILTER_BITMAP_FLAG);
            ink.setColorFilter(new ColorMatrixColorFilter(new float[]{
                    -.6f, -1.2f, -.2f, 0, 475,
                    -.6f, -1.2f, -.2f, 0, 475,
                    -.6f, -1.2f, -.2f, 0, 475,
                    0, 0, 0, 1, 0}));
            for (int i = 0; i < columns.size(); i++) {
                Rect box = columns.get(i);
                int top = i * views * row + 18;
                int pad = Math.max(1, box.width() / 11);
                int count = target.length();
                for (int j = 0; j < count; j++) {
                    Rect slice = new Rect(box.left - pad, box.top + box.height() * j / count,
                            box.right + pad, box.top + box.height() * (j + 1) / count);
                    int x = 26 + j * 64;
                    Rect dst = new Rect(x, top, x + 60, top + 60);
                    canvas.drawBitmap(src, slice, dst, ink);
                    dst.offset(0, row);
                    canvas.drawBitmap(src, slice, dst, original);
                }
                canvas.save();
                canvas.translate(24, top + 2 * row + 60);
                canvas.rotate(-90);
                canvas.drawBitmap(src, box, new Rect(0, 0, 60, 64*count), original);
                canvas.restore();
            }
            for (Rect box : recognize(sheet)) {
                int index = box.centerY() / (row * views);
                if (index >= 0 && index < columns.size() && box.width() > width / 2 && box.height() < row) {
                    addDistinct(hits, columns.get(index));
                }
            }
            Log.i("RaidOcr", "Vertical labels=" + columns.size() + ", matches=" + hits.size());
        } finally {
            sheet.recycle();
        }
    }

    private List<Rect> recognize(Bitmap view) throws Exception {
        Text result = Tasks.await(recognizer.process(InputImage.fromBitmap(view, 0)));
        List<Part> parts = new ArrayList<>();
        for (Text.TextBlock block : result.getTextBlocks()) {
            for (Text.Line line : block.getLines()) collect(parts, line);
        }
        List<Rect> boxes = new ArrayList<>();
        for (Part part : parts) {
            if (part.start == 0) join(parts, part, part.box, boxes);
        }
        return boxes;
    }

    // A row may contain several widely separated menu labels. Keep nearby words
    // together so a mention of the target inside chat or a mission isn't a hit.
    private void collect(List<Part> parts, Text.Line line) {
        if (addPart(parts, line.getText(), line.getBoundingBox())) return;
        StringBuilder text = new StringBuilder();
        Rect run = new Rect();
        for (Text.Element element : line.getElements()) {
            Rect box = element.getBoundingBox();
            if (box == null) return;
            if (!run.isEmpty() && box.left - run.right > .60f * Math.max(box.height(), run.height())) {
                addPart(parts, text.toString(), run);
                run = new Rect();
                text.setLength(0);
            }
            run.union(box);
            text.append(element.getText());
        }
        addPart(parts, text.toString(), run);
    }

    private static final class Part {
        final int start, end;
        final Rect box;
        Part(int start, int end, Rect box) {
            this.start = start;
            this.end = end;
            this.box = box;
        }
    }

    private boolean addPart(List<Part> parts, String text, Rect box) {
        if (box == null || box.isEmpty()) return false;
        String label = SEPARATORS.matcher(text).replaceAll("").replace('隊', '队').replace('襲', '袭').replace('豐','丰').replace('饒','饶').replace('間','间');
        label = label.replace('決','决').replace('鬥','斗').replace('場','场');
        int start = target.indexOf(label);
        if (start < 0 || label.isEmpty()) return false;
        parts.add(new Part(start, start + label.length(), box));
        return true;
    }

    /** Join only consecutive characters with compatible size, baseline and spacing. */
    private void join(List<Part> parts, Part last, Rect box, List<Rect> boxes) {
        if (last.end == target.length()) {
            addDistinct(boxes, box);
            return;
        }
        for (Part next : parts) {
            if (next.start != last.end) continue;
            Rect a = last.box, b = next.box;
            int size = Math.max(a.height(), b.height());
            if (Math.min(a.height(), b.height()) * 2 < size) continue;
            int dx = b.left - a.right, dy = b.top - a.bottom;
            boolean sameRow = Math.abs(a.centerY() - b.centerY()) < .48f * size
                    && dx > -.3f * size && dx < .85f * size;
            boolean stacked = Math.abs(a.centerX() - b.centerX()) < .48f * size
                    && dy > -.3f * size && dy < .60f * size;
            if (sameRow || stacked) {
                Rect combined = new Rect(box);
                combined.union(b);
                join(parts, next, combined, boxes);
            }
        }
    }

    private static void addDistinct(List<Rect> boxes, Rect box) {
        for (Rect other : boxes) {
            if (other.contains(box.centerX(), box.centerY()) &&
                    box.contains(other.centerX(), other.centerY())) return;
        }
        boxes.add(box);
    }
}

