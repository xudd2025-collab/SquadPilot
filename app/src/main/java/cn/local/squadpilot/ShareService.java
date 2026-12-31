package cn.local.squadpilot;

import android.app.*;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ServiceInfo;
import android.content.res.Configuration;
import android.graphics.Bitmap;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.hardware.display.DisplayManager;
import android.hardware.display.VirtualDisplay;
import android.media.Image;
import android.media.ImageReader;
import android.media.projection.MediaProjection;
import android.media.projection.MediaProjectionManager;
import android.os.*;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Display;
import android.view.WindowManager;
import android.widget.Toast;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** A single consent is used for one projection and one resizable virtual display. */
public final class ShareService extends Service {
    public interface Callback { void done(Bitmap frame, String error); }

    private static final String CHANNEL = "screen_share", STOP = "cn.local.squadpilot.STOP_SHARE";
    private static final String TAG = "SquadPilot";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());
    private static volatile ShareService live;

    public static void start(Context context, int resultCode, Intent data) {
        if (active() || resultCode != Activity.RESULT_OK || data == null) return;
        context.startForegroundService(new Intent(context, ShareService.class)
                .putExtra("result", resultCode).putExtra("consent", data));
    }

    public static void stop(Context context) {
        context.stopService(new Intent(context, ShareService.class));
    }

    public static boolean active() { return live != null; }

    public static void requestFrame(Callback callback) {
        MAIN.post(() -> {
            ShareService service = live;
            if (service == null) callback.done(null, "请先开启屏幕共享");
            else service.capture(callback);
        });
    }

    private final ExecutorService copier = Executors.newSingleThreadExecutor();
    private MediaProjection projection;
    private VirtualDisplay display;
    private WindowManager windows;
    private int width, height, density, rotation, contentWidth, contentHeight;
    private ImageReader reader;
    private Callback pending;
    private boolean copying;
    private final Runnable idleDetach = () -> { if (pending == null) closeReader(); };
    private int sequence;

    private final Runnable timeout = () -> finish(null, "共享画面超时，请重试");
    private final MediaProjection.Callback events = new MediaProjection.Callback() {
        @Override public void onStop() {
            if (live == ShareService.this) closeSession();
        }
        @Override public void onCapturedContentResize(int w, int h) {
            contentWidth = w;
            contentHeight = h;
            if (pending != null && (w != width || h != height)) {
                finish(null, "共享区域变化，请确认已共享整个屏幕");
            }
        }
    };

    private Notification notification() {
        NotificationManager nm = getSystemService(NotificationManager.class);
        nm.createNotificationChannel(new NotificationChannel(CHANNEL, "屏幕共享",
                NotificationManager.IMPORTANCE_LOW));
        PendingIntent stop = PendingIntent.getService(this, 1,
                new Intent(this, ShareService.class).setAction(STOP), PendingIntent.FLAG_IMMUTABLE);
        PendingIntent open = PendingIntent.getActivity(this, 2,
                new Intent(this, MainActivity.class), PendingIntent.FLAG_IMMUTABLE);
        Notification.Builder b = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.mark)
                .setContentTitle("火影任务助手正在共享屏幕")
                .setContentText("仅在查找入口时读取画面，点击下方按钮停止共享")
                .setContentIntent(open).setOngoing(true).setOnlyAlertOnce(true)
                .addAction(new Notification.Action.Builder(
                        android.graphics.drawable.Icon.createWithResource(this, android.R.drawable.ic_media_pause),
                        "停止共享", stop).build());
        if (Build.VERSION.SDK_INT >= 31) b.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE);
        return b.build();
    }

    @Override public IBinder onBind(Intent intent) { return null; }

    @Override public int onStartCommand(Intent intent, int flags, int startId) {
        if (intent == null || STOP.equals(intent.getAction())) {
            closeSession();
            return START_NOT_STICKY;
        }
        if (live == this) return START_NOT_STICKY;
        try {
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(401, notification(), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION);
            } else {
                startForeground(401, notification());
            }
            Intent data = Build.VERSION.SDK_INT >= 33
                    ? intent.getParcelableExtra("consent", Intent.class)
                    : intent.getParcelableExtra("consent");
            projection = getSystemService(MediaProjectionManager.class)
                    .getMediaProjection(intent.getIntExtra("result", Activity.RESULT_CANCELED), data);
            if (projection == null) throw new IllegalStateException("No projection");
            projection.registerCallback(events, MAIN);
            updateGeometry();
            // With no attached surface there are no idle frames to copy or store.
            display = projection.createVirtualDisplay("SquadPilot", width, height, density,
                    DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, null, null, MAIN);
            if (display == null) throw new IllegalStateException("No virtual display");
            live = this;
        } catch (RuntimeException e) {
            Log.w(TAG, "Could not start screen sharing", e);
            Toast.makeText(this, "无法共享屏幕，请重新授权", Toast.LENGTH_LONG).show();
            closeSession();
        }
        return START_NOT_STICKY;
    }

    private boolean updateGeometry() {
        Display screen = getSystemService(DisplayManager.class).getDisplay(Display.DEFAULT_DISPLAY);
        Rect bounds;
        int dpi;
        if (Build.VERSION.SDK_INT >= 30) {
            if (windows == null) {
                windows = createDisplayContext(screen).createWindowContext(
                        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY, null)
                        .getSystemService(WindowManager.class);
            }
            bounds = windows.getMaximumWindowMetrics().getBounds();
            dpi = getResources().getDisplayMetrics().densityDpi;
        } else {
            // Full physical display, including areas reserved for the system bars.
            DisplayMetrics metrics = new DisplayMetrics();
            screen.getRealMetrics(metrics);
            bounds = new Rect(0, 0, metrics.widthPixels, metrics.heightPixels);
            dpi = metrics.densityDpi;
        }
        int orientation = screen.getRotation();
        if (width == bounds.width() && height == bounds.height()
                && density == dpi && rotation == orientation) return false;
        if (display != null) display.resize(bounds.width(), bounds.height(), dpi);
        width = bounds.width();
        height = bounds.height();
        density = dpi;
        rotation = orientation;
        return true;
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        if (live != this) return;
        try {
            if (updateGeometry() && pending != null) finish(null, "屏幕方向已变化，请重试");
        } catch (RuntimeException e) {
            Log.w(TAG, "Display unavailable", e);
            closeSession();
        }
    }

    private void capture(Callback callback) {
        if (pending != null) { callback.done(null, "正在读取画面，请稍候"); return; }
        pending = callback;
        ++sequence;
        MAIN.removeCallbacks(idleDetach);
        try {
            if (updateGeometry()) closeReader();
            if (width <= height) { finish(null, "请切换到横屏游戏画面"); return; }
            if (reader != null && (reader.getWidth()!=width || reader.getHeight()!=height)) closeReader();
            if (reader == null) {
                reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 3);
                reader.setOnImageAvailableListener(this::read, MAIN);
                display.setSurface(reader.getSurface());
            }
            MAIN.postDelayed(timeout, 3000);
        } catch (RuntimeException | OutOfMemoryError e) {
            Log.w(TAG, "Cannot attach frame reader", e);
            finish(null, "无法获取共享画面，请重试");
        }
    }

    private void read(ImageReader source) {
        if (source != reader) return;
        final int id = sequence;
        try {
            Image image = source.acquireLatestImage();
            if (image == null) return;
            // Drain idle frames, never queue copies behind the recognizer.
            if (pending == null || copying) { image.close(); return; }
            copying = true;
            copier.execute(() -> {
                Bitmap frame = null;
                try (image) { frame = copyPixels(image); }
                catch (RuntimeException | OutOfMemoryError e) { Log.w(TAG, "Frame copy failed", e); }
                Bitmap result = frame;
                MAIN.post(() -> {
                    if (source == reader) copying = false;
                    deliver(id, result);
                });
            });
        } catch (RuntimeException e) {
            Log.w(TAG, "Cannot acquire frame", e);
            finish(null, "无法读取共享画面");
        }
    }

    private static Bitmap copyPixels(Image image) {
        int w = image.getWidth(), h = image.getHeight();
        Image.Plane plane = image.getPlanes()[0];
        int row = plane.getRowStride(), bytes = w * 4;
        if (plane.getPixelStride() != 4 || row < bytes) return null;
        ByteBuffer buffer = plane.getBuffer();
        if (row != bytes) {
            // The last row need not contain any trailing padding.
            ByteBuffer packed = ByteBuffer.allocate(bytes * h);
            int offset = buffer.position();
            for (int y = 0; y < h; y++) {
                int start = offset + y * row;
                ((Buffer) buffer).limit(start + bytes).position(start);
                packed.put(buffer);
            }
            buffer = packed;
            ((Buffer) buffer).flip();
        }
        Bitmap out = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888);
        try {
            out.copyPixelsFromBuffer(buffer);
            return out;
        } catch (RuntimeException | OutOfMemoryError e) {
            out.recycle();
            throw e;
        }
    }

    private void deliver(int id, Bitmap frame) {
        if (id != sequence || pending == null || live != this) {
            if (frame != null) frame.recycle();
            return;
        }
        String reason = null;
        try {
            if (frame == null) reason = "无法读取共享画面";
            else if (updateGeometry() || frame.getWidth() != width || frame.getHeight() != height)
                reason = "显示区域已变化，请重试";
            else if (contentWidth > 0 && (contentWidth != width || contentHeight != height))
                reason = "请重新授权共享整个屏幕";
        } catch (RuntimeException e) { reason = "屏幕已断开"; }
        if (reason != null && frame != null) frame.recycle();
        finish(reason == null ? frame : null, reason);
    }

    private void detach() {
        try { if (display != null) display.setSurface(null); }
        catch (RuntimeException e) { Log.w(TAG, "Screen sharing stopped", e); }
    }

    private void closeReader() {
        MAIN.removeCallbacks(idleDetach);
        ImageReader old = reader;
        reader = null;
        if (old == null) return;
        detach();
        old.setOnImageAvailableListener(null, null);
        if (copying) copier.execute(old::close);
        else old.close();
        copying = false;
    }

    private void finish(Bitmap frame, String error) {
        MAIN.removeCallbacks(timeout);
        if (error != null) closeReader();
        else MAIN.postDelayed(idleDetach, 850);
        Callback callback = pending;
        pending = null;
        if (callback != null) callback.done(frame, error);
    }

    private void closeSession() {
        release();
        stopSelf();
    }

    private void release() {
        if (live == this) live = null;
        contentWidth = contentHeight = 0;
        finish(null, "屏幕共享已停止");
        if (display != null) {
            try { display.release(); } catch (RuntimeException e) { Log.w(TAG, "Display release", e); }
            display = null;
        }
        if (projection != null) {
            projection.unregisterCallback(events);
            try { projection.stop(); } catch (RuntimeException e) { Log.w(TAG, "Projection release", e); }
            projection = null;
        }
        stopForeground(STOP_FOREGROUND_REMOVE);
    }

    @Override public void onDestroy() {
        release();
        copier.shutdown();
        super.onDestroy();
    }
}
