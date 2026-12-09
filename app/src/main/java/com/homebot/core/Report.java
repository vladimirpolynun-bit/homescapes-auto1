package com.homebot.core;

import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.ArrayDeque;

/** Журнал последних действий бота и текст репорта об ошибке (чтобы отправить разработчику). */
public final class Report {
    private static final int MAX = 80;
    private final ArrayDeque<String> lines = new ArrayDeque<>();
    private String lastError = null;

    public synchronized void log(String line) {
        if (lines.size() >= MAX) lines.removeFirst();
        lines.addLast(line);
    }

    public synchronized void error(Throwable t, String context) {
        StringWriter sw = new StringWriter();
        t.printStackTrace(new PrintWriter(sw));
        lastError = "ОШИБКА: " + t + "\nГде: " + context + "\n" + sw;
        log("!! " + t);
    }

    public synchronized boolean hasError() { return lastError != null; }

    public synchronized String text(String header) {
        StringBuilder sb = new StringBuilder();
        sb.append("Homescapes Авто - репорт\n").append(header).append("\n\n");
        if (lastError != null) sb.append(lastError).append("\n");
        sb.append("Последние действия:\n");
        for (String l : lines) sb.append(l).append('\n');
        return sb.toString();
    }
}
