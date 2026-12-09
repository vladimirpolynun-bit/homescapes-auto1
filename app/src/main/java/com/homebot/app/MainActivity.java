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

    static final int BLUE = Color.rgb(47, 123, 255);
    static final int BLUE_DARK = Color.rgb(20, 48, 95);
    static final int BLUE_SOFT = Color.rgb(234, 242, 255);
    static final int GRAY_BLUE = Color.rgb(101, 120, 150);

    private TextView state;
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

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setGravity(Gravity.CENTER_HORIZONTAL);
        root.setPadding(dp(22), dp(40), dp(22), dp(28));
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{Color.WHITE, Color.rgb(222, 236, 255)});
        root.setBackground(bg);

        // логотип
        TextView logo = new TextView(this);
        logo.setText("▶");
        logo.setTextSize(30);
        logo.setTextColor(Color.WHITE);
        logo.setGravity(Gravity.CENTER);
        logo.setBackground(shape(BLUE, 36, 0, 0));
        root.addView(logo, new LinearLayout.LayoutParams(dp(72), dp(72)));

        TextView title = new TextView(this);
        title.setText("Homescapes Авто");
        title.setTextSize(26);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextColor(BLUE_DARK);
        title.setGravity(Gravity.CENTER);
        root.addView(title, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        TextView sub = new TextView(this);
        sub.setText("Сам проходит уровни, пока вы отдыхаете");
        sub.setTextSize(14);
        sub.setTextColor(GRAY_BLUE);
        sub.setGravity(Gravity.CENTER);
        root.addView(sub, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 4));

        state = new TextView(this);
        state.setTextSize(13);
        state.setTypeface(Typeface.DEFAULT_BOLD);
        state.setGravity(Gravity.CENTER);
        state.setPadding(dp(16), dp(7), dp(16), dp(7));
        root.addView(state, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 14));

        root.addView(step("1", "Включите службу",
                "Нажмите кнопку ниже, найдите «Homescapes Авто» в списке и включите. Нужно один раз."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 22));
        root.addView(step("2", "Запустите",
                "Откроется игра, а поверх неё появится круглая бело-синяя кнопка. Её можно перетащить."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 10));
        root.addView(step("3", "Нажмите на кнопку",
                "На карте нажмите ▶. Бот сам играет, пропускает анимации и головоломки. Ещё раз нажмите, чтобы остановить."),
                lp(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT, 10));

        Button enable = new Button(this);
        enable.setText("Включить службу");
        enable.setAllCaps(false);
        enable.setTextSize(16);
        enable.setTypeface(Typeface.DEFAULT_BOLD);
        enable.setTextColor(BLUE);
        enable.setBackground(shape(Color.WHITE, 16, BLUE, 1.5f));
        enable.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        root.addView(enable, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(54), 24));

        Button run = new Button(this);
        run.setText("Запустить");
        run.setAllCaps(false);
        run.setTextSize(17);
        run.setTypeface(Typeface.DEFAULT_BOLD);
        run.setTextColor(Color.WHITE);
        run.setBackground(shape(BLUE, 16, 0, 0));
        run.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launch();
            }
        });
        root.addView(run, lp(LinearLayout.LayoutParams.MATCH_PARENT, dp(58), 12));

        ScrollView sv = new ScrollView(this);
        sv.setFillViewport(true);
        sv.addView(root);
        setContentView(sv);
    }

    private View step(String num, String head, String body) {
        LinearLayout row = new LinearLayout(this);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(shape(Color.WHITE, 18, Color.rgb(214, 228, 250), 1));

        TextView badge = new TextView(this);
        badge.setText(num);
        badge.setTextSize(16);
        badge.setTypeface(Typeface.DEFAULT_BOLD);
        badge.setTextColor(BLUE);
        badge.setGravity(Gravity.CENTER);
        badge.setBackground(shape(BLUE_SOFT, 18, 0, 0));
        row.addView(badge, new LinearLayout.LayoutParams(dp(36), dp(36)));

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f);
        cp.setMargins(dp(14), 0, 0, 0);

        TextView h = new TextView(this);
        h.setText(head);
        h.setTextSize(16);
        h.setTypeface(Typeface.DEFAULT_BOLD);
        h.setTextColor(BLUE_DARK);
        col.addView(h);

        TextView b = new TextView(this);
        b.setText(body);
        b.setTextSize(13);
        b.setTextColor(GRAY_BLUE);
        col.addView(b, lp(LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT, 2));
        row.addView(col, cp);
        return row;
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = BotService.instance != null;
        state.setText(on ? "●  Служба включена" : "●  Служба выключена");
        state.setTextColor(on ? Color.rgb(16, 150, 90) : Color.rgb(210, 70, 70));
        state.setBackground(shape(on ? Color.rgb(224, 247, 236) : Color.rgb(252, 232, 232), 20, 0, 0));
    }

    private void launch() {
        BotService s = BotService.instance;
        if (s == null) {
            Toast.makeText(this, "Сначала включите службу (кнопка «Включить службу»)", Toast.LENGTH_LONG).show();
            return;
        }
        s.showOverlay();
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
