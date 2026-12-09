package com.homebot.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Typeface;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.TextView;

import com.homebot.core.Brain;
import com.homebot.core.Frame;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

/**
 * Служба специальных возможностей: делает скриншоты экрана, отдаёт их Brain и выполняет
 * тапы/свайпы. Поверх игры показывает маленькое окно с кнопкой Старт/Стоп.
 */
public class BotService extends AccessibilityService {

    static volatile BotService instance;

    private final Handler main = new Handler(Looper.getMainLooper());
    private final Executor shotExecutor = Executors.newSingleThreadExecutor();

    private WindowManager wm;
    private LinearLayout overlay;
    private Button toggle;
    private TextView statusView;

    private static final long MIN_SHOT_INTERVAL_MS = 345;

    private volatile boolean running;
    private Thread worker;
    private int[] pixelBuf;

    @Override
    protected void onServiceConnected() {
        super.onServiceConnected();
        instance = this;
        wm = (WindowManager) getSystemService(WINDOW_SERVICE);
    }

    @Override
    public void onAccessibilityEvent(AccessibilityEvent event) {
        // не нужно
    }

    @Override
    public void onInterrupt() {
        stopBot();
    }

    @Override
    public void onDestroy() {
        stopBot();
        hideOverlay();
        instance = null;
        super.onDestroy();
    }

    // ------------------------------------------------------------------ окошко

    void showOverlay() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (overlay != null || wm == null) return;
                DisplayMetrics dm = new DisplayMetrics();
                wm.getDefaultDisplay().getRealMetrics(dm);
                int longSide = Math.max(dm.widthPixels, dm.heightPixels);
                int shortSide = Math.min(dm.widthPixels, dm.heightPixels);
                int w = (int) (longSide * 0.24);
                int h = (int) (shortSide * 0.10);

                overlay = new LinearLayout(BotService.this);
                overlay.setOrientation(LinearLayout.HORIZONTAL);
                overlay.setBackgroundColor(Color.argb(210, 20, 20, 20));
                overlay.setGravity(Gravity.CENTER_VERTICAL);

                toggle = new Button(BotService.this);
                toggle.setText("▶ Старт");
                toggle.setAllCaps(false);
                toggle.setTextSize(14);
                toggle.setTypeface(Typeface.DEFAULT_BOLD);
                toggle.setPadding(0, 0, 0, 0);
                toggle.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        if (running) stopBot();
                        else startBot();
                    }
                });
                overlay.addView(toggle, new LinearLayout.LayoutParams((int) (w * 0.42), h));

                statusView = new TextView(BotService.this);
                statusView.setTextColor(Color.WHITE);
                statusView.setTextSize(11);
                statusView.setText("Готов");
                statusView.setPadding(8, 0, 8, 0);
                overlay.addView(statusView, new LinearLayout.LayoutParams(0, h, 1f));

                Button close = new Button(BotService.this);
                close.setText("✕");
                close.setTextSize(14);
                close.setPadding(0, 0, 0, 0);
                close.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        stopBot();
                        hideOverlay();
                    }
                });
                overlay.addView(close, new LinearLayout.LayoutParams((int) (w * 0.14), h));

                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        w, h,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.x = 0;
                lp.y = 0;
                try {
                    wm.addView(overlay, lp);
                } catch (Exception e) {
                    overlay = null;
                }
            }
        });
    }

    void hideOverlay() {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (overlay != null && wm != null) {
                    try {
                        wm.removeView(overlay);
                    } catch (Exception ignored) {
                    }
                }
                overlay = null;
                toggle = null;
                statusView = null;
            }
        });
    }

    private void setStatus(final String text) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (statusView != null) statusView.setText(text);
            }
        });
    }

    private void setToggleText(final String text) {
        main.post(new Runnable() {
            @Override
            public void run() {
                if (toggle != null) toggle.setText(text);
            }
        });
    }

    // ------------------------------------------------------------------ бот

    void startBot() {
        if (running) return;
        running = true;
        setToggleText("■ Стоп");
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "homebot-loop");
        worker.start();
    }

    void stopBot() {
        running = false;
        Thread t = worker;
        if (t != null) t.interrupt();
        setToggleText("▶ Старт");
        setStatus("Остановлен");
    }

    private void loop() {
        Brain brain = new Brain(System.nanoTime());
        int shotFails = 0;
        int errorsInRow = 0;
        String lastStatus = "";
        long lastShotAt = 0;
        try {
            while (running) {
                // Android пускает скриншоты не чаще ~333 мс. Ждём только недостающее время, не больше.
                long sinceShot = android.os.SystemClock.uptimeMillis() - lastShotAt;
                if (sinceShot < MIN_SHOT_INTERVAL_MS) Thread.sleep(MIN_SHOT_INTERVAL_MS - sinceShot);
                lastShotAt = android.os.SystemClock.uptimeMillis();
                Frame f = capture();
                if (f == null) {
                    shotFails++;
                    if (shotFails % 10 == 3) setStatus("Нет скриншота, жду");
                    if (shotFails >= 3) Thread.sleep(500);
                    continue;
                }
                shotFails = 0;
                try {
                    Brain.Action a = brain.next(f);
                    String st = brain.status();
                    if (!st.equals(lastStatus)) {
                        lastStatus = st;
                        setStatus(st);
                    }
                    perform(a);
                    if (a.waitMs > 0) Thread.sleep(a.waitMs);
                    errorsInRow = 0;
                } catch (InterruptedException ie) {
                    throw ie;
                } catch (Throwable t) {
                    // Ошибку не глотаем: пишем репорт, показываем в окошке и продолжаем работу.
                    errorsInRow++;
                    brain.report().error(t, "brain/perform, кадр " + f.w + "x" + f.h);
                    saveReport(brain);
                    setStatus("Ошибка: " + t.getClass().getSimpleName() + " (репорт сохранён)");
                    if (errorsInRow >= 25) throw t;
                    Thread.sleep(300);
                }
            }
        } catch (InterruptedException ignored) {
            // остановка
        } catch (Throwable t) {
            brain.report().error(t, "loop");
            saveReport(brain);
            setStatus("Остановлен из-за ошибки: " + t.getClass().getSimpleName() + " - откройте приложение и нажмите «Репорт»");
        } finally {
            running = false;
            setToggleText("▶ Старт");
        }
    }

    private void saveReport(Brain brain) {
        try {
            String text = brain.report().text("Android " + android.os.Build.VERSION.SDK_INT + ", "
                    + android.os.Build.MODEL + " | " + brain.status());
            java.io.File out = new java.io.File(getFilesDir(), "report.txt");
            java.io.FileOutputStream fo = new java.io.FileOutputStream(out);
            try {
                fo.write(text.getBytes("UTF-8"));
            } finally {
                fo.close();
            }
        } catch (Throwable ignored) {
        }
    }

    private Frame capture() throws InterruptedException {
        final Frame[] out = new Frame[1];
        final CountDownLatch latch = new CountDownLatch(1);
        try {
            takeScreenshot(Display.DEFAULT_DISPLAY, shotExecutor, new TakeScreenshotCallback() {
                @Override
                public void onSuccess(ScreenshotResult result) {
                    try {
                        HardwareBuffer hb = result.getHardwareBuffer();
                        Bitmap hw = Bitmap.wrapHardwareBuffer(hb, result.getColorSpace());
                        if (hw != null) {
                            Bitmap bmp = hw.copy(Bitmap.Config.ARGB_8888, false);
                            hw.recycle();
                            if (bmp != null) {
                                int w = bmp.getWidth(), h = bmp.getHeight();
                                if (pixelBuf == null || pixelBuf.length < w * h) pixelBuf = new int[w * h];
                                bmp.getPixels(pixelBuf, 0, w, 0, 0, w, h);
                                bmp.recycle();
                                out[0] = new Frame(pixelBuf, w, h);
                            }
                        }
                        hb.close();
                    } catch (Throwable ignored) {
                        out[0] = null;
                    } finally {
                        latch.countDown();
                    }
                }

                @Override
                public void onFailure(int errorCode) {
                    latch.countDown();
                }
            });
        } catch (Throwable t) {
            return null;
        }
        if (!latch.await(3, TimeUnit.SECONDS)) return null;
        return out[0];
    }

    private void perform(Brain.Action a) throws InterruptedException {
        if (a.kind == Brain.Kind.WAIT) return;
        GestureDescription.Builder gb = new GestureDescription.Builder();
        long total;
        if (a.kind == Brain.Kind.TAP) {
            gb.addStroke(new GestureDescription.StrokeDescription(point(a.x1, a.y1), 0, 60));
            total = 60;
        } else if (a.kind == Brain.Kind.SWIPE) {
            Path p = new Path();
            p.moveTo(a.x1, a.y1);
            p.lineTo(a.x2, a.y2);
            gb.addStroke(new GestureDescription.StrokeDescription(p, 0, Math.max(50, a.durationMs)));
            total = Math.max(50, a.durationMs);
        } else { // TAPTAP: тап по первой клетке, затем по второй
            gb.addStroke(new GestureDescription.StrokeDescription(point(a.x1, a.y1), 0, 60));
            gb.addStroke(new GestureDescription.StrokeDescription(point(a.x2, a.y2), 230, 60));
            total = 290;
        }
        final CountDownLatch done = new CountDownLatch(1);
        boolean ok = dispatchGesture(gb.build(), new GestureResultCallback() {
            @Override
            public void onCompleted(GestureDescription g) {
                done.countDown();
            }

            @Override
            public void onCancelled(GestureDescription g) {
                done.countDown();
            }
        }, null);
        if (ok) done.await(total + 1500, TimeUnit.MILLISECONDS);
    }

    private static Path point(int x, int y) {
        Path p = new Path();
        p.moveTo(x, y);
        return p;
    }
}
