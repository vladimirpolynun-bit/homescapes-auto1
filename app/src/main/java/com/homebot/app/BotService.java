package com.homebot.app;

import android.accessibilityservice.AccessibilityService;
import android.accessibilityservice.GestureDescription;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.graphics.Bitmap;
import android.graphics.Color;
import android.graphics.PixelFormat;
import android.graphics.Path;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.hardware.HardwareBuffer;
import android.os.Handler;
import android.os.Looper;
import android.util.DisplayMetrics;
import android.view.Display;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.WindowManager;
import android.view.accessibility.AccessibilityEvent;
import android.view.animation.OvershootInterpolator;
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
    private TextView toggle;
    private TextView statusView;
    private WindowManager.LayoutParams overlayLp;
    private ObjectAnimator pulseX, pulseY;

    static final int PINK = Color.rgb(255, 255, 255);
    static final int INK = Color.rgb(0, 0, 0);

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
        // Система иногда "прерывает" службу сама (например, при показе системных окон). Бот от этого не останавливаем:
        // остановить его можно только кнопкой.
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
                int h = (int) (shortSide * 0.10);
                int w = (int) (longSide * 0.26);
                int gap = Math.max(4, h / 10);

                overlay = new LinearLayout(BotService.this);
                overlay.setOrientation(LinearLayout.HORIZONTAL);
                overlay.setGravity(Gravity.CENTER_VERTICAL);

                // круглая кнопка Старт/Стоп; её же можно перетаскивать по экрану
                toggle = new TextView(BotService.this);
                toggle.setGravity(Gravity.CENTER);
                toggle.setTypeface(Typeface.DEFAULT_BOLD);
                toggle.setTextSize(18);
                applyToggleLook(false);
                toggle.setOnTouchListener(dragListener(true));
                overlay.addView(toggle, new LinearLayout.LayoutParams(h, h));

                // белая «таблетка» со статусом
                statusView = new TextView(BotService.this);
                statusView.setTextColor(Color.rgb(255, 255, 255));
                statusView.setShadowLayer(10f, 0f, 0f, PINK);
                statusView.setTextSize(11);
                statusView.setText("✔ Успешный запуск");
                statusView.setGravity(Gravity.CENTER_VERTICAL);
                statusView.setMaxLines(2);
                statusView.setPadding(h / 3, 0, h / 3, 0);
                GradientDrawable pill = new GradientDrawable();
                pill.setColor(Color.argb(240, 0, 0, 0));
                pill.setCornerRadius(h / 2f);
                pill.setStroke(Math.max(2, h / 28), PINK);
                statusView.setBackground(pill);
                statusView.setOnTouchListener(dragListener(false));
                LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(w - h * 2, (int) (h * 0.78));
                sp.setMargins(gap, 0, gap, 0);
                overlay.addView(statusView, sp);

                // маленький крестик, чтобы убрать кнопку
                TextView close = new TextView(BotService.this);
                close.setText("✕");
                close.setTextSize(13);
                close.setGravity(Gravity.CENTER);
                close.setTextColor(PINK);
                close.setShadowLayer(8f, 0f, 0f, PINK);
                GradientDrawable cg = new GradientDrawable();
                cg.setShape(GradientDrawable.OVAL);
                cg.setColor(Color.argb(240, 0, 0, 0));
                cg.setStroke(Math.max(2, h / 28), PINK);
                close.setBackground(cg);
                close.setOnClickListener(new View.OnClickListener() {
                    @Override
                    public void onClick(View v) {
                        stopBot();
                        hideOverlay();
                    }
                });
                overlay.addView(close, new LinearLayout.LayoutParams((int) (h * 0.62), (int) (h * 0.62)));

                WindowManager.LayoutParams lp = new WindowManager.LayoutParams(
                        WindowManager.LayoutParams.WRAP_CONTENT, WindowManager.LayoutParams.WRAP_CONTENT,
                        WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                                | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                                | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
                        PixelFormat.TRANSLUCENT);
                lp.gravity = Gravity.TOP | Gravity.START;
                lp.x = 0;
                lp.y = 0;
                overlayLp = lp;
                try {
                    wm.addView(overlay, lp);
                    overlay.setAlpha(0f);
                    overlay.setScaleX(0.6f);
                    overlay.setScaleY(0.6f);
                    overlay.setPivotX(0f);
                    overlay.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(500)
                            .setInterpolator(new OvershootInterpolator(1.6f)).start();
                    main.removeCallbacks(ticker);
                    main.postDelayed(ticker, 3000);
                    main.postDelayed(new Runnable() {
                        @Override
                        public void run() {
                            if (statusView != null && !running && !everStarted
                                    && "✔ Успешный запуск".contentEquals(statusView.getText())) {
                                statusView.setText("Готов. Нажмите ▶");
                            }
                        }
                    }, 2200);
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
                main.removeCallbacks(ticker);
                if (overlay != null && wm != null) {
                    try {
                        wm.removeView(overlay);
                    } catch (Exception ignored) {
                    }
                }
                overlay = null;
                overlayLp = null;
                toggle = null;
                statusView = null;
            }
        });
    }

    // Что показывать в окошке: обычно «Уровней: N · время», а важное (застрял, ищет поле, подсказка, ошибка) - ненадолго.
    private volatile String transientText;
    private volatile long transientUntil;
    private long elapsedBase;
    private long runStart;
    private int levelsBase;
    private volatile Brain curBrain;
    private boolean everStarted;
    private String shownText = "";
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            refreshStatus();
            main.postDelayed(this, 1000);
        }
    };

    private static boolean important(String st) {
        return st.contains("ищу поле") || st.contains("Поле не найдено") || st.contains("нет ходов")
                || st.contains("одсказк") || st.contains("Игра не видна") || st.contains("Нет скриншота")
                || st.contains("Ошибка") || st.contains("ошибки") || st.contains("ещё идёт");
    }

    private static String fmtTime(long ms) {
        long sec = ms / 1000;
        return String.format(java.util.Locale.US, "%d:%02d:%02d", sec / 3600, (sec / 60) % 60, sec % 60);
    }

    private void setStatus(final String text) {
        // важное показываем ненадолго (4 секунды после последнего появления)
        if (!important(text)) return;
        transientText = text;
        transientUntil = android.os.SystemClock.uptimeMillis() + 4000;
        main.post(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
            }
        });
    }

    private void refreshStatus() {
        if (statusView == null || !everStarted) return;
        long now = android.os.SystemClock.uptimeMillis();
        String text;
        String tt = transientText;
        if (tt != null && now < transientUntil) {
            text = tt;
        } else {
            long el = elapsedBase + (running ? now - runStart : 0);
            Brain b = curBrain;
            int lv = levelsBase + (running && b != null ? b.levels() : 0);
            text = (running ? "" : "⏸ ") + "Уровней: " + lv + " · " + fmtTime(el);
        }
        if (!text.equals(shownText)) {
            shownText = text;
            statusView.setText(text);
        }
    }

    /** Круглая кнопка: в покое чёрная с неоново-розовым ▶, во время работы розовая с чёрным ■ и пульсацией. */
    private void applyToggleLook(boolean on) {
        if (toggle == null) return;
        GradientDrawable g = new GradientDrawable();
        g.setShape(GradientDrawable.OVAL);
        if (on) {
            g.setColor(PINK);
            g.setStroke(4, Color.WHITE);
            toggle.setTextColor(INK);
            toggle.setShadowLayer(0f, 0f, 0f, PINK);
            toggle.setText("■");
        } else {
            g.setColor(INK);
            g.setStroke(5, PINK);
            toggle.setTextColor(PINK);
            toggle.setShadowLayer(14f, 0f, 0f, PINK);
            toggle.setText("▶");
        }
        toggle.setBackground(g);
        if (pulseX != null) pulseX.cancel();
        if (pulseY != null) pulseY.cancel();
        toggle.setScaleX(1f);
        toggle.setScaleY(1f);
        if (on) {
            pulseX = ObjectAnimator.ofFloat(toggle, "scaleX", 1f, 1.14f);
            pulseY = ObjectAnimator.ofFloat(toggle, "scaleY", 1f, 1.14f);
            for (ObjectAnimator a : new ObjectAnimator[]{pulseX, pulseY}) {
                a.setDuration(650);
                a.setRepeatCount(ValueAnimator.INFINITE);
                a.setRepeatMode(ValueAnimator.REVERSE);
                a.start();
            }
        }
    }

    /** Перетаскивание всего окошка за кнопку или за строку статуса; короткое касание кнопки запускает или останавливает бота. */
    private View.OnTouchListener dragListener(final boolean tapToggles) {
        return new View.OnTouchListener() {
            private float downX, downY;
            private int startX, startY;
            private boolean moved;

            @Override
            public boolean onTouch(View v, MotionEvent e) {
                if (overlayLp == null || overlay == null) return false;
                switch (e.getAction()) {
                    case MotionEvent.ACTION_DOWN:
                        downX = e.getRawX();
                        downY = e.getRawY();
                        startX = overlayLp.x;
                        startY = overlayLp.y;
                        moved = false;
                        return true;
                    case MotionEvent.ACTION_MOVE:
                        float dx = e.getRawX() - downX, dy = e.getRawY() - downY;
                        if (Math.abs(dx) + Math.abs(dy) > 24) moved = true;
                        if (moved) {
                            overlayLp.x = startX + (int) dx;
                            overlayLp.y = startY + (int) dy;
                            try {
                                wm.updateViewLayout(overlay, overlayLp);
                            } catch (Exception ignored) {
                            }
                        }
                        return true;
                    case MotionEvent.ACTION_UP:
                        if (!moved && tapToggles) {
                            if (running) stopBot();
                            else startBot();
                        }
                        return true;
                    default:
                        return true;
                }
            }
        };
    }

    private void setToggleOn(final boolean on) {
        main.post(new Runnable() {
            @Override
            public void run() {
                applyToggleLook(on);
            }
        });
    }

    // ------------------------------------------------------------------ бот

    void startBot() {
        if (running) return;
        running = true;
        everStarted = true;
        runStart = android.os.SystemClock.uptimeMillis();
        transientText = null;
        setToggleOn(true);
        worker = new Thread(new Runnable() {
            @Override
            public void run() {
                loop();
            }
        }, "homebot-loop");
        worker.start();
    }

    void stopBot() {
        if (running) {
            elapsedBase += android.os.SystemClock.uptimeMillis() - runStart;
            Brain cb = curBrain;
            if (cb != null) levelsBase += cb.levels();
            curBrain = null;
        }
        running = false;
        Thread t = worker;
        if (t != null) t.interrupt();
        setToggleOn(false);
        transientText = null;
        main.post(new Runnable() {
            @Override
            public void run() {
                refreshStatus();
            }
        });
    }

    private void loop() {
        Brain brain = new Brain(System.nanoTime());
        curBrain = brain;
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
                    }
                    setStatus(st);
                    perform(a);
                    if (a.waitMs > 0) Thread.sleep(a.waitMs);
                    errorsInRow = 0;
                } catch (InterruptedException ie) {
                    throw ie;
                } catch (Throwable t) {
                    // Ошибка в одном кадре не должна останавливать бота: показываем её в окошке и идём дальше.
                    errorsInRow++;
                    setStatus("Ошибка: " + t.getClass().getSimpleName());
                    if (errorsInRow >= 25) throw t;
                    Thread.sleep(300);
                }
            }
        } catch (InterruptedException ignored) {
            // остановка
        } catch (Throwable t) {
            setStatus("Остановлен из-за ошибки: " + t.getClass().getSimpleName());
        } finally {
            stopBot();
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

    private volatile long lastGestureAt;

    /** Попадает ли точка в наше окошко: тап туда нажал бы нашу же кнопку ■ и остановил бота. */
    private boolean underOverlay(int x, int y) {
        View ov = overlay;
        WindowManager.LayoutParams lp = overlayLp;
        if (ov == null || lp == null) return false;
        int w = ov.getWidth(), h = ov.getHeight();
        if (w <= 0 || h <= 0) return false;
        int m = 12;
        return x >= lp.x - m && x <= lp.x + w + m && y >= lp.y - m && y <= lp.y + h + m;
    }

    private void perform(Brain.Action a) throws InterruptedException {
        if (a.kind == Brain.Kind.WAIT) return;
        if (underOverlay(a.x1, a.y1) || (a.kind != Brain.Kind.TAP && underOverlay(a.x2, a.y2))) {
            Thread.sleep(150);
            return;
        }
        lastGestureAt = android.os.SystemClock.uptimeMillis();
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
        lastGestureAt = android.os.SystemClock.uptimeMillis();
    }

    private static Path point(int x, int y) {
        Path p = new Path();
        p.moveTo(x, y);
        return p;
    }
}
