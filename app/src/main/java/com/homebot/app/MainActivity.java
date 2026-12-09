package com.homebot.app;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.graphics.Color;
import android.os.Bundle;
import android.provider.Settings;
import android.view.View;
import android.widget.Button;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

public class MainActivity extends Activity {

    private TextView state;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        int pad = (int) (getResources().getDisplayMetrics().density * 16);

        LinearLayout root = new LinearLayout(this);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(pad, pad, pad, pad);

        TextView title = new TextView(this);
        title.setText("Homescapes Авто");
        title.setTextSize(24);
        title.setTextColor(Color.BLACK);
        root.addView(title);

        state = new TextView(this);
        state.setTextSize(16);
        state.setPadding(0, pad / 2, 0, pad / 2);
        root.addView(state);

        TextView help = new TextView(this);
        help.setTextSize(15);
        help.setTextColor(Color.DKGRAY);
        help.setText("1. Нажмите «Включить службу», найдите в списке «Homescapes Авто» и включите её "
                + "(это нужно один раз).\n\n"
                + "2. Вернитесь сюда и нажмите «Запустить». Откроется игра, а сверху слева появится "
                + "маленькое окно с кнопкой «Старт».\n\n"
                + "3. Откройте экран с картой и нажмите «Старт». Бот сам нажимает уровни, играет, "
                + "пропускает анимации и головоломки. Кнопка «Стоп» останавливает его, «✕» убирает окно.");
        root.addView(help);

        Button enable = new Button(this);
        enable.setText("1. Включить службу");
        enable.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                startActivity(new Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS));
            }
        });
        root.addView(enable);

        Button run = new Button(this);
        run.setText("2. Запустить");
        run.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                launch();
            }
        });
        root.addView(run);

        Button rep = new Button(this);
        rep.setText("Репорт (отправить журнал и ошибку)");
        rep.setOnClickListener(new View.OnClickListener() {
            @Override
            public void onClick(View v) {
                sendReport();
            }
        });
        root.addView(rep);

        ScrollView sv = new ScrollView(this);
        sv.addView(root);
        setContentView(sv);
    }

    @Override
    protected void onResume() {
        super.onResume();
        boolean on = BotService.instance != null;
        state.setText(on ? "Служба включена" : "Служба выключена");
        state.setTextColor(on ? Color.rgb(20, 130, 40) : Color.rgb(190, 40, 40));
    }

    private void sendReport() {
        String text;
        try {
            java.io.File in = new java.io.File(getFilesDir(), "report.txt");
            if (!in.exists()) {
                Toast.makeText(this, "Репорта пока нет: ошибок не было", Toast.LENGTH_LONG).show();
                return;
            }
            java.io.FileInputStream fi = new java.io.FileInputStream(in);
            java.io.ByteArrayOutputStream bo = new java.io.ByteArrayOutputStream();
            byte[] buf = new byte[4096];
            int n;
            while ((n = fi.read(buf)) > 0) bo.write(buf, 0, n);
            fi.close();
            text = bo.toString("UTF-8");
        } catch (Exception e) {
            Toast.makeText(this, "Не удалось прочитать репорт: " + e, Toast.LENGTH_LONG).show();
            return;
        }
        android.content.ClipboardManager cm = (android.content.ClipboardManager) getSystemService(CLIPBOARD_SERVICE);
        if (cm != null) cm.setPrimaryClip(android.content.ClipData.newPlainText("report", text));
        Intent send = new Intent(Intent.ACTION_SEND);
        send.setType("text/plain");
        send.putExtra(Intent.EXTRA_TEXT, text);
        startActivity(Intent.createChooser(send, "Отправить репорт"));
        Toast.makeText(this, "Репорт скопирован в буфер", Toast.LENGTH_LONG).show();
    }

    private void launch() {
        BotService s = BotService.instance;
        if (s == null) {
            Toast.makeText(this, "Сначала включите службу (кнопка 1)", Toast.LENGTH_LONG).show();
            return;
        }
        s.showOverlay();
        Intent game = findGame();
        if (game != null) {
            game.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
            startActivity(game);
        } else {
            Toast.makeText(this, "Игру не нашёл. Откройте её сами - окно «Старт» уже поверх", Toast.LENGTH_LONG).show();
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
