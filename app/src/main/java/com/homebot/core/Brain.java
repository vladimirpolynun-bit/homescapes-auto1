package com.homebot.core;

import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Мозг бота: получает кадр экрана, возвращает следующее действие (тап, свайп или ожидание).
 * Не зависит от Android, поэтому проверяется обычными тестами на скриншотах.
 *
 * Цикл: карта -> тап по зелёной кнопке справа внизу -> окно уровня "Играть" или окно
 * головоломки "Пропустить" -> игра: ищем лучший ход и свайпаем -> уровень закончился ->
 * анимации награды (много тапов) -> снова карта.
 */
public final class Brain {

    public enum Kind { WAIT, TAP, SWIPE, TAPTAP }

    public static final class Action {
        public final Kind kind;
        public final int x1, y1, x2, y2;
        public final int durationMs;
        public final int waitMs;
        public final String note;

        private Action(Kind kind, int x1, int y1, int x2, int y2, int durationMs, int waitMs, String note) {
            this.kind = kind;
            this.x1 = x1;
            this.y1 = y1;
            this.x2 = x2;
            this.y2 = y2;
            this.durationMs = durationMs;
            this.waitMs = waitMs;
            this.note = note;
        }

        static Action wait(int ms, String note) {
            return new Action(Kind.WAIT, 0, 0, 0, 0, 0, ms, note);
        }

        static Action tap(int x, int y, int waitMs, String note) {
            return new Action(Kind.TAP, x, y, x, y, 60, waitMs, note);
        }

        static Action swipe(int x1, int y1, int x2, int y2, int dur, int waitMs, String note) {
            return new Action(Kind.SWIPE, x1, y1, x2, y2, dur, waitMs, note);
        }

        static Action tapTap(int x1, int y1, int x2, int y2, int waitMs, String note) {
            return new Action(Kind.TAPTAP, x1, y1, x2, y2, 60, waitMs, note);
        }

        @Override
        public String toString() {
            return kind + " (" + x1 + "," + y1 + ")->(" + x2 + "," + y2 + ") wait=" + waitMs + " [" + note + "]";
        }
    }

    // Способы сделать ход: 0 - быстрый свайп, 1 - медленный свайп, 2 - два тапа подряд.
    private static final int MODES = 3;

    private final Random rnd;
    private final Set<String> blacklist = new HashSet<>();

    // состояние уровня
    private boolean inLevel;
    private int outFrames;
    private boolean haveLastSig;
    private int lastSig;
    private MoveFinder.Move pending;
    private int sigBefore;
    private int unchanged;
    private int pendWait;
    private int idleWait;
    private int fails;
    private int mode;
    private int noMoves;
    private int boardMissing;

    // общая статистика
    private int moves;
    private int movesThisLevel;
    private int levels;
    private int failedMoves;

    // состояние вне уровня
    private int mapTick;
    private int unknownFrames;
    private int popupFrames;
    private String status = "Ожидание";

    public Brain(long seed) {
        this.rnd = new Random(seed);
    }

    public int moves() { return moves; }
    public int levels() { return levels; }
    public int failedMoves() { return failedMoves; }
    public String status() { return status; }

    public Action next(Frame f) {
        Vision.Screen s = Vision.classify(f);
        if (s == Vision.Screen.LEVEL) {
            outFrames = 0;
            inLevel = true;
            mapTick = 0;
            unknownFrames = 0;
            popupFrames = 0;
            return onLevel(f);
        }
        leaveLevel();
        switch (s) {
            case POPUP_PUZZLE:
                unknownFrames = 0;
                popupFrames = 0;
                status = "Головоломка: пропускаю";
                return Action.tap(f.x(1020), f.y(945), 800, "skip puzzle");
            case POPUP_LEVEL:
                unknownFrames = 0;
                popupFrames = 0;
                status = "Запускаю уровень";
                return Action.tap(f.x(1200), f.y(945), 1200, "play level");
            case MAP:
                unknownFrames = 0;
                popupFrames = 0;
                return onMap(f);
            case POPUP_OTHER:
                popupFrames++;
                status = "Неизвестное окно";
                return onUnknown(f, true);
            default:
                popupFrames = 0;
                return onUnknown(f, false);
        }
    }

    // ------------------------------------------------------------------------------------------

    private void leaveLevel() {
        if (!inLevel) return;
        outFrames++;
        if (outFrames >= 3) {
            inLevel = false;
            if (movesThisLevel >= 3) levels++;
            movesThisLevel = 0;
            haveLastSig = false;
            pending = null;
            unchanged = 0;
            pendWait = 0;
            idleWait = 0;
            fails = 0;
            noMoves = 0;
            blacklist.clear();
        }
    }

    private Action onMap(Frame f) {
        mapTick++;
        status = "Карта: жму кнопку уровня";
        // Жмём кнопку уровня/головоломки в правом нижнем углу. Много быстрых тапов
        // подряд заодно пропускают анимацию наград (монеты, +10 и т.п.).
        return Action.tap(f.x(2210), f.y(975), 420, "map level button");
    }

    private Action onUnknown(Frame f, boolean popup) {
        unknownFrames++;
        if (unknownFrames < 8) {
            if (!popup) status = "Жду (загрузка/анимация)";
            return Action.wait(450, "unknown wait");
        }
        if (unknownFrames > 80) {
            status = "Игра не видна. Открой игру";
            return Action.wait(1500, "idle: game not visible");
        }
        status = "Пропускаю анимацию/окно";
        int[] btn = Vision.findGreenButton(f);
        int k = unknownFrames % 4;
        if (btn != null && k != 3) {
            return Action.tap(btn[0], btn[1], 500, "generic green button");
        }
        if (k == 3) return Action.tap(f.x(1200), f.y(950), 400, "generic bottom tap");
        return Action.tap(f.x(1200), f.y(540), 400, "generic center tap");
    }

    // ------------------------------------------------------------------------------------------

    private Action onLevel(Frame f) {
        Board b = Vision.parseBoard(f);
        if (b == null) {
            boardMissing++;
            status = "Уровень: ищу поле";
            return Action.wait(400, "board not found");
        }
        boardMissing = 0;
        int sig = b.signature();
        boolean same = haveLastSig && sig == lastSig;
        haveLastSig = true;
        lastSig = sig;
        boolean stable = same && b.gravityOk();

        if (pending != null) {
            if (sig == sigBefore) {
                unchanged++;
                if (unchanged < 3) {
                    status = "Уровень: жду реакции";
                    return Action.wait(450, "await reaction");
                }
                // Ход не сработал (игра вернула фишки обратно или жест не принят).
                blacklist.add(key(sigBefore, pending));
                failedMoves++;
                fails++;
                if (fails % 4 == 0) mode = (mode + 1) % MODES; // пробуем другой способ жеста
                pending = null;
                pendWait = 0;
                haveLastSig = false;
                idleWait = 0;
                // дальше выберем следующий ход (после стабилизации ниже)
                return Action.wait(150, "move failed");
            } else {
                if (!stable && pendWait < 14) {
                    pendWait++;
                    status = "Уровень: жду, пока всё упадёт";
                    return Action.wait(350, "settling");
                }
                moves++;
                movesThisLevel++;
                fails = 0;
                pending = null;
                pendWait = 0;
            }
        }

        if (!stable && idleWait < 14) {
            idleWait++;
            status = "Уровень: жду стабилизации";
            return Action.wait(300, "wait stable");
        }
        idleWait = 0;

        List<MoveFinder.Move> ranked = MoveFinder.rank(b.g, rnd);
        MoveFinder.Move pick = null;
        for (MoveFinder.Move m : ranked) {
            if (!blacklist.contains(key(sig, m))) {
                pick = m;
                break;
            }
        }
        if (pick == null) {
            List<MoveFinder.Move> all = MoveFinder.allSwaps(b.g);
            Collections.shuffle(all, rnd);
            for (MoveFinder.Move m : all) {
                if (!blacklist.contains(key(sig, m))) {
                    pick = m;
                    break;
                }
            }
        }
        if (pick == null) {
            noMoves++;
            if (noMoves >= 6) {
                blacklist.clear();
                noMoves = 0;
            }
            status = "Уровень: нет ходов, жду";
            return Action.wait(1200, "no moves");
        }
        noMoves = 0;

        pending = pick;
        sigBefore = sig;
        unchanged = 0;
        pendWait = 0;
        haveLastSig = false;
        if (blacklist.size() > 3000) blacklist.clear();

        int x1 = (int) Math.round(b.cx(pick.c1)), y1 = (int) Math.round(b.cy(pick.r1));
        int x2 = (int) Math.round(b.cx(pick.c2)), y2 = (int) Math.round(b.cy(pick.r2));
        status = "Играю | ходов " + moves + " | уровней " + levels;
        String note = "move " + pick;
        if (mode == 0) return Action.swipe(x1, y1, x2, y2, 160, 650, note);
        if (mode == 1) return Action.swipe(x1, y1, x2, y2, 380, 750, note);
        return Action.tapTap(x1, y1, x2, y2, 700, note);
    }

    private static String key(int sig, MoveFinder.Move m) {
        return sig + ":" + m.key();
    }
}
