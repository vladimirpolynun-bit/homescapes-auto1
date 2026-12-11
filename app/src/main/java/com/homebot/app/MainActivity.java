package com.homebot.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.os.Bundle;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.view.MotionEvent;
import android.view.animation.OvershootInterpolator;
import android.view.animation.DecelerateInterpolator;
import android.provider.Settings;
import android.view.Gravity;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    // неоново-розовый на чёрном
    static final int PINK = Color.rgb(255, 255, 255);
    static final int PINK_SOFT = Color.rgb(48, 48, 48);
    static final int INK = Color.rgb(0, 0, 0);
    static final int CARD = Color.rgb(16, 16, 16);
    static final int TEXT = Color.rgb(255, 255, 255);
    static final int MUTED = Color.rgb(165, 165, 165);

    private TextView state;
    private TextView banner;
    private View logoView;
    private float dens;

    private int dp(float v) {
        return (int) (v * dens + 0.5f);
    }

    private GradientDrawable shape(int fill, float radiusDp, int strokeColor, float strokeDp) {
        GradientDrawable g = new GradientDrawable();
        g.setColor(fill);
        g.setCornerRadius(dp(radiusDp));
        if (strokeDp > 0) g.setStroke(dp(strokeDp), strokeColor);
        return g;
    }

    private LinearLayout.LayoutParams lp(int w, int h, float topDp) {
        LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(w, h);
        p.setMargins(0, dp(topDp), 0, 0);
        return p;
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        dens = getResources().getDisplayMetrics().density;
        getWindow().setStatusBarColor(INK);
        getWindow().setNavigationBarColor(Color.rgb(22, 22, 22));

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(20), dp(28), dp(20), dp(24));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{INK, Color.rgb(22, 22, 22)});
        root.setBackground(bg);

        // фото сверху
        android.widget.ImageView hero = new android.widget.ImageView(this);
        hero.setImageResource(R.drawable.hero);
        hero.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
        hero.setBackground(shape(INK, 18, PINK, 1.5f));
        logoView = hero;
        ObjectAnimator lx = ObjectAnimator.ofFloat(hero, "scaleX", 1f, 1.03f);
        ObjectAnimator ly = ObjectAnimator.ofFloat(hero, "scaleY", 1f, 1.03f);
        for (ObjectAnimator an : new ObjectAnimator[]{lx, ly}) {
            an.setDuration(1800);
            an.setRepeatCount(ValueAnimator.INFINITE);
            an.setRepeatMode(ValueAnimator.REVERSE);
            an.start();
        }
        root.addView(hero, new LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(200)));

        TextView title = new TextView(this);
        title.setText("Homescapes Авто");
        title.setTextSize(24);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(TEXT);
        title.setShadowLayer(16f, 0f, 0f, PINK);
        title.setGravity(Gravity.CENTER);
        root.addView(title, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        TextView sub = new TextView(this);
        sub.setText("Сам проходит уровни, пока вы отдыхаете");
        sub.setTextSize(14);
        sub.setTextColor(MUTED);
        sub.setGravity(Gravity.CENTER);
        root.addView(sub, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 4));

        state = new TextView(this);
        state.setTextSize(13);
        state.setTypeface(Typeface.DEFAULT_BOLD);
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(16), dp(7), dp(16), dp(7));
        root.addView(state, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        banner = new TextView(this);
        banner.setTextSize(16);
        banner.setTypeface(Typeface.DEFAULT_BOLD);
        banner.setTextColor(INK);
        banner.setGravity(Gravity.CENTER);
        banner.setPadding(dp(22), dp(8), dp(22), dp(8));
        banner.setBackground(shape(PINK, 26, Color.WHITE, 1.5f));
        banner.setAlpha(0f);
        root.addView(banner, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 10));

        root.addView(step("1", "Включите службу",
                "Кнопка ниже, найдите «Homescapes Авто» и включите. Один раз."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 16));
        root.addView(step("2", "Запустите",
                "Откроется игра, поверх неё появится розовая кнопка (её можно перетащить)."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 10));
        root.addView(step("3", "Нажмите на кнопку",
                "Нажмите ▶: бот сам играет. Нажмите ещё раз, чтобы остановить."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 10));

        View spacer = new View(this);
        root.addView(spacer, new LinearLayout.LayoutParams(1, 0, 1f));

        Button enable = new Button(this);
        enable.setText("Включить службу");
        enable.setAllCaps(false);
        enable.setTextSize(16);
        enable.setTypeface(Typeface.DEFAULT_BOLD);
        enable.setTextColor(PINK);
        enable.setShadowLayer(10f, 0f, 0f, PINK);
        enable.setBackground(shape(INK, 16, PINK, 2f));
        pressEffect(enable);
        enable.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        root.addView(enable, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(52), 12));

        Button run = new Button(this);
        run.setText("Запустить");
        run.setAllCaps(false);
        run.setTextSize(17);
        run.setTypeface(Typeface.DEFAULT_BOLD);
        run.setTextColor(INK);
        run.setBackground(shape(PINK, 16, Color.WHITE, 1.5f));
        pressEffect(run);
        run.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launch();
            }
        });
        root.addView(run, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(56), 10));

        // оживляем: заголовок «дышит» свечением, кнопка «Запустить» пульсирует, фото плавает
        final TextView ttl = title;
        ValueAnimator glow = ValueAnimator.ofFloat(4f, 26f);
        glow.setDuration(1300);
        glow.setRepeatCount(ValueAnimator.INFINITE);
        glow.setRepeatMode(ValueAnimator.REVERSE);
        glow.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
            @Override
            public void onAnimationUpdate(ValueAnimator a) {
                ttl.setShadowLayer((Float) a.getAnimatedValue(), 0f, 0f, PINK);
            }
        });
        glow.start();
        ObjectAnimator rx = ObjectAnimator.ofFloat(run, "scaleX", 1f, 1.035f);
        ObjectAnimator ry = ObjectAnimator.ofFloat(run, "scaleY", 1f, 1.06f);
        ObjectAnimator ex = ObjectAnimator.ofFloat(enable, "alpha", 1f, 0.78f);
        ObjectAnimator fl = ObjectAnimator.ofFloat(logoView, "translationY", -dp(4), dp(4));
        ObjectAnimator tl = ObjectAnimator.ofFloat(logoView, "rotation", -1.2f, 1.2f);
        for (ObjectAnimator an : new ObjectAnimator[]{rx, ry, ex, fl, tl}) {
            an.setDuration(1500);
            an.setRepeatCount(ValueAnimator.INFINITE);
            an.setRepeatMode(ValueAnimator.REVERSE);
            an.start();
        }

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    private int stepIndex = 0;

    private View step(String num, String head, String body) {
        View v = stepInner(num, head, body);
        v.setAlpha(0f);
        v.setTranslationY(dp(40));
        v.animate().alpha(1f).translationY(0f).setDuration(520).setStartDelay(250L + 160L * stepIndex)
                .setInterpolator(new DecelerateInterpolator()).start();
        stepIndex++;
        return v;
    }

    private View stepInner(String num, String head, String body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(12), dp(10), dp(12), dp(10));
        row.setBackground(shape(CARD, 18, PINK, 1.2f));

        TextView badge = new TextView(this);
        badge.setText(num);
        badge.setTextSize(16);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(PINK);
        badge.setShadowLayer(10f, 0f, 0f, PINK);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(shape(PINK_SOFT, 18, 0, 0));
        row.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cp.setMargins(dp(14), 0, 0, 0);

        TextView h = new TextView(this);
        h.setText(head);
        h.setTextSize(16);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(TEXT);
        col.addView(h);

        TextView b = new TextView(this);
        b.setText(body);
        b.setTextSize(13);
        b.setTextColor(MUTED);
        col.addView(b, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 2));
        row.addView(col, cp);
        return row;
    }

    /** Кнопка слегка «вжимается» при касании. */
    private void pressEffect(final View b) {
        b.setOnTouchListener(new View.OnTouchListener() {
            @Override
            public boolean onTouch(View v, MotionEvent e) {
                int a = e.getAction();
                if (a == MotionEvent.ACTION_DOWN) {
                    v.animate().scaleX(0.95f).scaleY(0.95f).setDuration(90).start();
                } else if (a == MotionEvent.ACTION_UP || a == 3) {
                    v.animate().scaleX(1f).scaleY(1f).setDuration(140).start();
                }
                return false;
            }
        });
    }

    private void showBanner(String text, boolean ok) {
        banner.setText(text);
        banner.setBackground(shape(ok ? PINK : Color.rgb(60, 60, 60), 26, Color.WHITE, 1.5f));
        banner.setTextColor(ok ? INK : TEXT);
        banner.setAlpha(0f);
        banner.setScaleX(0.3f);
        banner.setScaleY(0.3f);
        banner.setTranslationX(0f);
        banner.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(480)
                .setInterpolator(new OvershootInterpolator(2.2f)).start();
        if (!ok) {
            ObjectAnimator shake = ObjectAnimator.ofFloat(banner, "translationX", 0f, -dp(14), dp(14), -dp(9), dp(9), 0f);
            shake.setDuration(420);
            shake.setStartDelay(300);
            shake.start();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = BotService.instance != null;
        state.setText(on ? "●  Служба включена" : "●  Служба выключена");
        state.setTextColor(on ? Color.rgb(255, 255, 255) : Color.rgb(170, 170, 170));
        state.setShadowLayer(10f, 0f, 0f, on ? Color.rgb(255, 255, 255) : Color.rgb(120, 120, 120));
        state.setBackground(shape(INK, 20, on ? Color.rgb(255, 255, 255) : Color.rgb(120, 120, 120), 1.5f));
    }

    private void launch() {
        final BotService s = BotService.instance;
        if (s == null) {
            showBanner("Сначала включите службу", false);
            return;
        }
        s.showOverlay();
        showBanner("✔  Успешный запуск", true);
        ObjectAnimator spin = ObjectAnimator.ofFloat(logoView, "rotation", 0f, 360f);
        spin.setDuration(700);
        spin.start();
        banner.postDelayed(new Runnable() {
            @Override
            public void run() {
                openGame();
            }
        }, 1100);
    }

    private void openGame() {
        Intent game = findGame();
        if (game != null) {
            game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(game);
        } else {
            Toast.makeText(this, "Игру не нашёл. Откройте её сами: кнопка бота уже поверх", Toast.LENGTH_LONG).show();
            Intent home = new Intent(Intent.ACTION_MAIN);
            home.addCategory(Intent.CATEGORY_HOME);
            home.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(home);
        }
    }

    private Intent findGame() {
        PackageManager pm = getPackageManager();
        Intent q = new Intent(Intent.ACTION_MAIN);
        q.addCategory(Intent.CATEGORY_LAUNCHER);
        List<ResolveInfo> list = pm.queryIntentActivities(q, 0);
        for (ResolveInfo ri : list) {
            String pkg = ri.activityInfo.packageName;
            if (pkg.equals(getPackageName())) continue;
            CharSequence label = ri.loadLabel(pm);
            String l = label == null ? "" : label.toString().toLowerCase(Locale.ROOT);
            if (l.contains("homescape") || pkg.toLowerCase(Locale.ROOT).contains("homescape")) {
                Intent i = new Intent(Intent.ACTION_MAIN);
                i.addCategory(Intent.CATEGORY_LAUNCHER);
                i.setComponent(new ComponentName(pkg, ri.activityInfo.name));
                return i;
            }
        }
        return null;
    }
}
