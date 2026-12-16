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
 * Цикл: карта -> тап по кнопке справа внизу -> окно уровня "Играть" или окно головоломки
 * "Пропустить" -> игра: ищем лучший ход и свайпаем -> уровень закончился ->
 * анимации награды (много тапов) -> снова карта.
 *
 * Скорость: сам Brain не ждёт лишнего (waitMs около нуля). Темп задаёт служба: скриншоты не чаще
 * минимального интервала Android (около 340 мс).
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
    /** Сколько клеток может отличаться между соседними кадрами из-за подсказок игры, бликов и т.п. */
    private static final int NOISE = 4;

    private final Random rnd;
    private final Set<String> blacklist = new HashSet<>();
    private int[][] blacklistBase;

    // состояние уровня
    private boolean inLevel;
    private int outFrames;
    private int[][] lastGrid;
    private MoveFinder.Move pending;
    private int[][] beforeGrid;
    private int unchanged;
    private int pendWait;
    private int idleWait;
    private int calmStreak;
    private int idleCap = 4;
    private int pendCap = 5;
    private static final int IDLE_CAP0 = 4, PEND_CAP0 = 5;
    private int capHits;
    private int fails;
    private int mode;
    private int noMoves;
    // Память о фишках, которые не сдвинулись (заморожены, в цепях, в паутине и т.п.)
    private int[][] cellFails;
    private int[][] lockUntil;

    // общая статистика
    private int moves;
    private int movesThisLevel;
    /** Сколько настоящих ходов сделано на этом уровне; не обнуляется финалом, только новым уровнем. Финал возможен после 3 ходов. */
    private int playedThisLevel;
    private int levels;
    private int failedMoves;

    // состояние вне уровня
    private int unknownFrames;
    /** Сколько кадров подряд экран не похож на уровень, считая от последнего кадра уровня. */
    private int sinceLevel = 1000;
    /** Сколько кадров ждём, не тапая, если только что был уровень (эффекты и вспышки закрывают поле). */
    private static final int HOLD_FRAMES = 5;
    private String status = "Ожидание";
    /** Уровень пройден: на месте счётчика ходов монеты; пропускаем анимацию частыми тапами. */
    private boolean finishing;
    private int goneFrames;
    // Финал со взломанным запасом ходов: уровень выигран, оставшиеся ходы превращаются в самолётики и монеты.
    // Цифры счётчика при этом бегут вниз каждый кадр, а обычный ход меняет их один раз.
    private int[] prevSlot;
    private int slotChangeStreak;
    private long frameNo;
    private long finaleUntil = -1;
    private String lastPickKey = "";
    // Защита от ложного «уровень пройден»: на настоящем финале поле меняется (самолётики, монеты, падающие фишки),
    // а если экран всё ещё уровень, поле стоит на месте и ходы возможны - значит, мы ошиблись.
    private int[][] finGrid;
    private int finStatic;
    private int boardMiss;
    private Board geom;
    private boolean slotChangedNow;
    private long suppressUntil = -1;
    private int falseFin;
    private boolean finCounted;
    private int coinFrames;
    private int vetoes;
    public int vetoes() { return vetoes; }
    /** Постоянные "дыры" под фишками (пустые плитки поля): их не считаем незаконченным падением. */
    private boolean[][] permViol;
    // Подсказка игры: если свои ходы не получаются, ищем фишки, которые игра сама подсвечивает (они шевелятся).
    private int failStreak;
    private boolean hintMode;
    private int hintFrames;
    private int[][][] hintPrev;
    private double[][] hintEnergy;
    private int[][] hintHits;
    private static final int HINT_MIN_FRAMES = 8, HINT_MAX_FRAMES = 32;
    private int hintsUsed;
    // Ход, который игра не приняла, запоминаем вместе с окрестностью (5x5 вокруг обеих клеток): пока рядом ничего не
    // изменилось (лёд, цепи, паутина всё ещё на месте), его не повторяем, даже если на другом конце поля что-то убрали.
    private final java.util.HashSet<String> failedLocal = new java.util.HashSet<String>();

    private static String localKey(int[][] g, MoveFinder.Move m) {
        StringBuilder sb = new StringBuilder(m.key()).append('#');
        int R = g.length, C = g[0].length;
        int r0 = Math.min(m.r1, m.r2) - 2, r1 = Math.max(m.r1, m.r2) + 2;
        int c0 = Math.min(m.c1, m.c2) - 2, c1 = Math.max(m.c1, m.c2) + 2;
        for (int r = r0; r <= r1; r++)
            for (int c = c0; c <= c1; c++)
                sb.append(r >= 0 && c >= 0 && r < R && c < C ? g[r][c] : 99).append(',');
        return sb.toString();
    }
    // Бустеры (ракета, бомба, самолётики...) можно не двигать, а просто нажать на них.
    public static volatile double tapScore = 200.0;
    private int tapOk, tapFail, taps;
    public int taps() { return taps; }
    private boolean tapsOn() { return tapFail < 4 + 2 * tapOk; }
    private static boolean isTap(MoveFinder.Move m) { return m.r1 == m.r2 && m.c1 == m.c2; }
    // Перебор: если подсказку не нашли, пробуем по очереди все соседние пары (игра сама примет только допустимые).
    private boolean probeMode;
    private boolean pendingIsProbe;
    private final java.util.ArrayList<MoveFinder.Move> probeQueue = new java.util.ArrayList<MoveFinder.Move>();
    private int[][][] hintFirst;
    private int probes;
    private int probeFails;
    public int probes() { return probes; }

    private void startProbe(int[][] cur) {
        probeQueue.clear();
        java.util.ArrayList<MoveFinder.Move> good = new java.util.ArrayList<MoveFinder.Move>();
        java.util.ArrayList<MoveFinder.Move> rest = new java.util.ArrayList<MoveFinder.Move>();
        java.util.HashSet<String> known = new java.util.HashSet<String>();
        for (MoveFinder.Move m : MoveFinder.allSwaps(cur, null)) known.add(m.key());
        int R = cur.length, C = cur[0].length;
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                for (int d = 0; d < 2; d++) {
                    int r2 = d == 0 ? r : r + 1, c2 = d == 0 ? c + 1 : c;
                    if (r2 >= R || c2 >= C) continue;
                    if (cur[r][c] == Board.EMPTY || cur[r2][c2] == Board.EMPTY) continue;
                    if (cur[r][c] == cur[r2][c2]) continue;
                    MoveFinder.Move m = new MoveFinder.Move(r, c, r2, c2, 0);
                    if (known.contains(m.key()) || known.contains(r2 + "," + c2 + ">" + r + "," + c)) good.add(m);
                    else rest.add(m);
                }
            }
        }
        for (int r = 0; r < R; r++)
            for (int c = 0; c < C; c++)
                if (cur[r][c] == Board.SPECIAL) good.add(new MoveFinder.Move(r, c, r, c, 0));
        java.util.Random rr = new java.util.Random(frameNo * 31 + 5);
        java.util.Collections.shuffle(good, rr);
        java.util.Collections.shuffle(rest, rr);
        probeQueue.addAll(good);
        probeQueue.addAll(rest);
        probeMode = !probeQueue.isEmpty();
    }
    private long lastSuccessFrame;
    private boolean pendingIsHint;
    private final java.util.HashSet<String> hintBad = new java.util.HashSet<String>();
    public int hintsUsed() { return hintsUsed; }
    private int repeatPicks;


    public Brain(long seed) {
        this.rnd = new Random(seed);
    }

    public int moves() { return moves; }
    /** Только для тестов. */
    public void forceMovesThisLevelForTest(int n) { movesThisLevel = n; playedThisLevel = n; }
    public int levels() { return levels; }
    public int failedMoves() { return failedMoves; }
    public String status() { return status; }
    /** Текущий способ жеста: 0 - быстрый свайп, 1 - медленный, 2 - два тапа (для тестов). */
    public int mode() { return mode; }

    public Action next(Frame f) {
        return next0(f);
    }

    private Action next0(Frame f) {
        Vision.Screen s = Vision.classify(f);
        // Конец уровня: на месте счётчика ходов золотая монета. Пока она видна - тапаем в центр, на каком бы экране
        // это ни было (во время анимации экран перестаёт выглядеть как уровень, монета всё равно видна).
        // Второй признак: цифры счётчика ходов исчезли (экран при этом всё ещё похож на уровень).
        if (s == Vision.Screen.LEVEL && Vision.countGone(f)) goneFrames++;
        else goneFrames = 0;
        frameNo++;
        if (s == Vision.Screen.LEVEL) {
            int[] slot = Vision.movesSlotPrint(f);
            boolean changed = Vision.movesSlotChange(prevSlot, slot) > 0.015;
            slotChangedNow = changed;
            prevSlot = slot;
            // В начале уровня число ходов тоже "крутится" (набегает), это не финал. Финал возможен только после
            // нескольких настоящих ходов на этом уровне.
            if (playedThisLevel < 3) {
                slotChangeStreak = 0;
            } else {
                slotChangeStreak = changed ? slotChangeStreak + 1 : 0;
                if (slotChangeStreak >= 3) finaleUntil = frameNo + 8;       // цифры бегут подряд: идёт финал
                else if (changed && frameNo <= finaleUntil) finaleUntil = frameNo + 8;
            }
        } else {
            prevSlot = null;
            slotChangeStreak = 0;
        }
        boolean finale = frameNo <= finaleUntil;
        boolean coinSeen = Vision.coinsInMoves(f);
        coinFrames = coinSeen ? coinFrames + 1 : 0;
        boolean suppressed = s == Vision.Screen.LEVEL && frameNo <= suppressUntil;
        boolean coinsNow = s != Vision.Screen.MAP && s != Vision.Screen.POPUP_LEVEL && s != Vision.Screen.POPUP_PUZZLE
                && (playedThisLevel >= 3 || finishing) && !suppressed
                && ((coinSeen && (s != Vision.Screen.LEVEL || coinFrames >= 2)) || goneFrames >= 2 || finale);
        if (coinsNow && s == Vision.Screen.LEVEL && finishing) {
            // проверка: поле на настоящем финале не стоит неподвижно
            Board fb = Vision.parseBoard(f);
            if (fb != null) {
                if (finGrid != null && finGrid.length == fb.g.length && finGrid[0].length == fb.g[0].length
                        && Board.diff(finGrid, fb.g) <= 1 && !slotChangedNow) finStatic++;
                else finStatic = 0;
                finGrid = Board.copyOf(fb.g);
                if (finStatic >= 8) {
                    // ошиблись: это обычный уровень
                    vetoes++;
                    falseFin++;
                    finishing = false;
                    finaleUntil = -1;
                    goneFrames = 0;
                    slotChangeStreak = 0;
                    coinFrames = 0;
                    finStatic = 0;
                    finGrid = null;
                    if (finCounted && levels > 0) levels--;
                    finCounted = false;
                    movesThisLevel = Math.max(movesThisLevel, 1);
                    suppressUntil = frameNo + (falseFin >= 3 ? 1000000 : 60L << falseFin);
                    status = "Уровень ещё идёт: продолжаю играть";
                    return Action.wait(0, "veto false finish");
                }
            }
        }
        if (coinsNow) {
            if (!finishing) {
                finishing = true;
                finStatic = 0;
                finGrid = null;
                finCounted = movesThisLevel >= 1;
                if (movesThisLevel >= 1) levels++;
                movesThisLevel = 0;
            }
            pending = null;
            beforeGrid = null;
            lastGrid = null;
            inLevel = true;
            sinceLevel = 0;
            outFrames = 0;
            status = "Уровень пройден: пропускаю анимацию";
            return Action.tap(f.x(1200), f.y(540), 0, "skip finish animation");
        }
        finishing = false;
        finaleUntil = -1;
        if (s == Vision.Screen.LEVEL) {
            outFrames = 0;
            inLevel = true;
            unknownFrames = 0;
            sinceLevel = 0;
            return onLevel(f);
        }
        sinceLevel++;
        // После уровня выходит сцена с Остином (наряд зависит от сложности): интерфейса игры нет. Быстро тапаем в центр.
        if (s == Vision.Screen.UNKNOWN && inLevel && sinceLevel <= 60 && playedThisLevel >= 3 && Vision.fullScene(f)) {
            status = "Сцена после уровня: пропускаю";
            if (movesThisLevel >= 1) {
                levels++;
                movesThisLevel = 0;
            }
            return Action.tap(f.x(1200), f.y(540), 0, "skip finish scene");
        }
        // Только что играли и экран вдруг непонятный (вспышка бустера, эффект, мигание): это не конец уровня.
        // Ничего не нажимаем, чтобы не сбить игру, и просто ждём. Настоящий конец уровня придёт как карта или окно.
        if (s == Vision.Screen.UNKNOWN && inLevel && movesThisLevel > 0 && sinceLevel <= HOLD_FRAMES) {
            status = "Уровень: экран закрыт эффектом, жду";
            return Action.wait(0, "hold: effect over level");
        }
        leaveLevel();
        switch (s) {
            case POPUP_PUZZLE:
                unknownFrames = 0;
                status = "Головоломка: пропускаю";
                return Action.tap(f.x(1020), f.y(945), 500, "skip puzzle");
            case POPUP_LEVEL:
                unknownFrames = 0;
                status = "Запускаю уровень";
                playedThisLevel = 0;
                movesThisLevel = 0;
                idleCap = IDLE_CAP0;
                pendCap = PEND_CAP0;
                capHits = 0;
                suppressUntil = -1;
                falseFin = 0;
                geom = null;
                failedLocal.clear();
                tapOk = 0;
                tapFail = 0;
                probeMode = false;
                pendingIsProbe = false;
                lastSuccessFrame = 0;
                hintBad.clear();
                finishing = false;
                finaleUntil = -1;
                return Action.tap(f.x(1200), f.y(945), 900, "play level");
            case MAP:
                unknownFrames = 0;
                return onMap(f);
            case POPUP_OTHER:
                status = "Неизвестное окно";
                return onUnknown(f, true);
            default:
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
            playedThisLevel = 0;
            lastGrid = null;
            pending = null;
            beforeGrid = null;
            blacklistBase = null;
            unchanged = 0;
            pendWait = 0;
            idleWait = 0;
            fails = 0;
            noMoves = 0;
            cellFails = null;
            lockUntil = null;
            blacklist.clear();
            permViol = null;
            failStreak = 0;
            hintMode = false;
            hintPrev = null;
            hintEnergy = null;
            hintBase = null;
        }
    }

    /** Память о клетках годна для этой сетки и ход лежит внутри неё (размер сетки мог измениться). */
    private boolean memOk(int[][] cur, MoveFinder.Move m) {
        if (cellFails == null || cellFails.length != cur.length || cellFails[0].length != cur[0].length) return false;
        return m.r1 >= 0 && m.r2 >= 0 && m.r1 < cur.length && m.r2 < cur.length
                && m.c1 >= 0 && m.c2 >= 0 && m.c1 < cur[0].length && m.c2 < cur[0].length;
    }

    private void ensureCellMem(int rows, int cols) {
        if (cellFails == null || cellFails.length != rows || cellFails[0].length != cols) {
            cellFails = new int[rows][cols];
            lockUntil = new int[rows][cols];
        }
    }

    /** Клетки, которые пока не трогаем; null, если таких нет. */
    private boolean[][] lockMask(int rows, int cols) {
        boolean[][] m = new boolean[rows][cols];
        boolean any = false;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (lockUntil[r][c] > moves) {
                    m[r][c] = true;
                    any = true;
                }
            }
        }
        return any ? m : null;
    }

    private Action onMap(Frame f) {
        status = "Карта: жму кнопку уровня";
        // Жмём кнопку уровня/головоломки в правом нижнем углу. Много быстрых тапов
        // подряд заодно пропускают анимацию наград (монеты, +10 и т.п.).
        return Action.tap(f.x(2210), f.y(975), 200, "map level button");
    }

    private Action onUnknown(Frame f, boolean popup) {
        unknownFrames++;
        // Тёмное неизвестное окно пропускаем сразу, как любое другое; непонятный экран без окна (загрузка) ждём чуть-чуть.
        if (!popup && unknownFrames < 3) {
            status = "Жду (загрузка/анимация) " + Vision.metrics(f);
            return Action.wait(100, "unknown wait");
        }
        if (!popup && unknownFrames > 120) {
            status = "Игра не видна. Открой игру";
            return Action.wait(1200, "idle: game not visible");
        }
        status = "Пропускаю окно " + Vision.metrics(f);
        int[] btn = Vision.findGreenButton(f);
        int k = unknownFrames % 4;
        if (btn != null && k != 3) {
            return Action.tap(btn[0], btn[1], 150, "generic green button");
        }
        if (k == 3) return Action.tap(f.x(1200), f.y(950), 150, "generic bottom tap");
        return Action.tap(f.x(1200), f.y(540), 150, "generic center tap");
    }

    // ------------------------------------------------------------------------------------------

    private Action onLevel(Frame f) {
        Board b = Vision.parseBoard(f);
        // Почти весь уровень пройден: линий решётки почти нет, поле не находится или находится кусочком.
        // Тогда читаем его по решётке, запомненной на этом уровне.
        if (geom != null && (b == null || b.rows * b.cols < 0.6 * geom.rows * geom.cols)) {
            Board hb = Vision.parseWith(f, geom);
            if (hb != null) b = hb;
        } else if (b != null) {
            geom = b;
        }
        if (b == null) {
            // Экран похож на уровень, а поля нет (конец уровня с панелями, окошко, нестандартная раскладка).
            // Нельзя висеть вечно: сначала чуть ждём, потом тапаем по очереди: зелёная кнопка, центр, низ экрана.
            boardMiss++;
            if (boardMiss < 6) {
                status = "Уровень: ищу поле";
                return Action.wait(0, "board not found");
            }
            status = "Поле не найдено: пропускаю экран";
            int[] btn = Vision.findGreenButton(f);
            int k = boardMiss % 4;
            if (btn != null && k != 3) return Action.tap(btn[0], btn[1], 150, "no board: green button");
            if (k == 3) return Action.tap(f.x(1200), f.y(950), 150, "no board: bottom tap");
            return Action.tap(f.x(1200), f.y(540), 150, "no board: center tap");
        }
        boardMiss = 0;
        int[][] cur = b.g;
        // "Спокойное" поле: два соседних кадра почти одинаковы (допускаем шум от подсказок) и ничего не висит в воздухе.
        boolean calm = lastGrid != null && Board.diff(lastGrid, cur) <= NOISE;
        lastGrid = Board.copyOf(cur);
        calmStreak = calm ? calmStreak + 1 : 0;
        // Поле стоит на месте, но "гравитация" не сходится (клетка с необычным видом распознана как пустая) - дальше ждать
        // бессмысленно: два спокойных кадра подряд достаточно.
        boolean[][] ign = (permViol != null && permViol.length == cur.length && permViol[0].length == cur[0].length) ? permViol : null;
        boolean stable = calm && (b.gravityOk(ign) || calmStreak >= 2);

        if (pending != null) {
            MoveFinder.Move m = pending;
            boolean sameDims = beforeGrid != null && beforeGrid.length == cur.length
                    && beforeGrid[0].length == cur[0].length;
            // Настоящий ход меняет обе клетки или заметную часть поля (убирается минимум 3 фишки и всё падает).
            // Покачивание замороженной фишки может изменить 3-5 клеток, это не ход.
            boolean changed = !sameDims || Board.diff(beforeGrid, cur) >= 6
                    || (cur[m.r1][m.c1] != beforeGrid[m.r1][m.c1] && cur[m.r2][m.c2] != beforeGrid[m.r2][m.c2]);
            if (!changed) {
                unchanged++;
                if (unchanged < 2) {
                    status = "Уровень: жду реакции";
                    return Action.wait(0, "await reaction");
                }
                if (pendingIsProbe) {
                    probeFails++;
                    if (probeFails >= 6) {
                        // шесть неудач подряд при переборе: возможно, игра не принимает именно этот жест
                        probeFails = 0;
                        mode = (mode + 1) % MODES;
                        failedLocal.clear();
                    }
                    pendingIsProbe = false;
                    pending = null;
                    pendWait = 0;
                    lastGrid = null;
                    idleWait = 0;
                    return Action.wait(0, "probe failed");
                }
                if (isTap(m)) {
                    // Нажатие на «бустер» ничего не дало (это был не бустер или нажатие не принято): запоминаем и идём дальше.
                    tapFail++;
                    blacklist.add(m.key());
                    pending = null;
                    pendWait = 0;
                    lastGrid = null;
                    idleWait = 0;
                    return Action.wait(0, "tap failed");
                }
                // Ход не сработал: игра не двинула фишки (заморожены, в цепях, в паутине) или не приняла жест.
                if (pendingIsHint) hintBad.add(m.key());
                pendingIsHint = false;
                blacklist.add(m.key());
                if (failedLocal.size() > 3000) failedLocal.clear();
                failedLocal.add(localKey(beforeGrid, m));
                failedMoves++;
                failStreak++;
                boolean fresh = true;
                if (memOk(cur, m)) {
                    fresh = cellFails[m.r1][m.c1] == 0 && cellFails[m.r2][m.c2] == 0;
                    cellFails[m.r1][m.c1]++;
                    cellFails[m.r2][m.c2]++;
                    // Не двигаем эти клетки несколько ходов: лёд тает, когда рядом что-то убирают.
                    lockUntil[m.r1][m.c1] = moves + (cellFails[m.r1][m.c1] >= 2 ? 10 : 3);
                    lockUntil[m.r2][m.c2] = moves + (cellFails[m.r2][m.c2] >= 2 ? 10 : 3);
                }
                // Способ жеста меняем, только если отказы идут по "свежим" клеткам: повторные отказы на одних и тех же
                // клетках - это заморозка, а не сломанный жест.
                if (fresh) {
                    fails++;
                    if (fails >= 4) {
                        mode = (mode + 1) % MODES;
                        fails = 0;
                        failedLocal.clear(); // отказы были из-за жеста, а не из-за поля
                        failStreak = 0; // другой способ жеста: сначала пробуем его, а не подсказку
                    }
                }
                pending = null;
                pendWait = 0;
                lastGrid = null;
                idleWait = 0;
                if (failStreak >= 4) startHint(cur);
                return Action.wait(0, "move failed");
            }
            if (!stable && pendWait < pendCap) {
                pendWait++;
                status = "Уровень: жду, пока всё упадёт";
                return Action.wait(0, "settling");
            }
            moves++;
            movesThisLevel++;
            playedThisLevel++;
            lastSuccessFrame = frameNo;
            if (isTap(m)) tapOk++;
            probeFails = 0;
            probeMode = false;
            pendingIsProbe = false;
            hintBad.clear();
            pendingIsHint = false;
            fails = 0;
            failStreak = 0;
            if (memOk(cur, m)) {
                cellFails[m.r1][m.c1] = 0;
                cellFails[m.r2][m.c2] = 0;
                lockUntil[m.r1][m.c1] = 0;
                lockUntil[m.r2][m.c2] = 0;
            }
            pending = null;
            pendWait = 0;
        }

        if (hintMode) return hintStep(f, b);
        if (lastSuccessFrame == 0 || lastSuccessFrame > frameNo) lastSuccessFrame = frameNo;
        if (stable && !probeMode && frameNo - lastSuccessFrame > 50) {
            // долго нет ни одного удачного хода (лёд, цепи и т.п.): спрашиваем у игры подсказку
            lastSuccessFrame = frameNo;
            startHint(cur);
            return Action.wait(0, "no progress: hint");
        }

        if (!stable && idleWait < idleCap) {
            idleWait++;
            if (idleWait == idleCap) {
                // ждали до упора: поле не успокаивается (постоянная анимация). Дальше на этом уровне ждём меньше.
                capHits++;
                if (capHits >= 2) {
                    idleCap = 2;
                    pendCap = 2;
                }
            }
            status = "Уровень: жду стабилизации";
            return Action.wait(0, "wait stable");
        }
        idleWait = 0;
        permViol = b.gravityViolations();

        // Чёрный список ходов относится к конкретному положению поля.
        if (blacklistBase == null || Board.diff(blacklistBase, cur) > NOISE) {
            blacklist.clear();
            blacklistBase = Board.copyOf(cur);
        }

        ensureCellMem(cur.length, cur[0].length);
        boolean[][] mask = lockMask(cur.length, cur[0].length);
        List<MoveFinder.Move> ranked = MoveFinder.rankDeep(cur, rnd, mask);
        if (ranked.isEmpty() && mask != null) ranked = MoveFinder.rankDeep(cur, rnd, null); // всё "заморожено": пробуем всё равно
        if (tapsOn()) {
            // Нажатие на бустер: отдельный ход-кандидат. Уходит в оценку наравне с обменами.
            boolean any = false;
            for (int r = 0; r < cur.length; r++) {
                for (int c = 0; c < cur[0].length; c++) {
                    if (cur[r][c] != Board.SPECIAL) continue;
                    if (mask != null && mask[r][c]) continue;
                    if (!any) {
                        ranked = new java.util.ArrayList<MoveFinder.Move>(ranked);
                        any = true;
                    }
                    ranked.add(new MoveFinder.Move(r, c, r, c, tapScore + 0.2 * r + rnd.nextDouble() * 0.5));
                }
            }
            if (any) {
                java.util.Collections.sort(ranked, new java.util.Comparator<MoveFinder.Move>() {
                    @Override
                    public int compare(MoveFinder.Move a, MoveFinder.Move b2) {
                        return Double.compare(b2.score, a.score);
                    }
                });
            }
        }
        MoveFinder.Move pick = null;
        for (MoveFinder.Move m : ranked) {
            if (!blacklist.contains(m.key()) && !failedLocal.contains(localKey(cur, m))) {
                pick = m;
                break;
            }
        }
        if (pick == null) {
            List<MoveFinder.Move> all = MoveFinder.allSwaps(cur, mask);
            if (all.isEmpty() && mask != null) all = MoveFinder.allSwaps(cur, null);
            Collections.shuffle(all, rnd);
            for (MoveFinder.Move m : all) {
                if (!blacklist.contains(m.key())) {
                    pick = m;
                    break;
                }
            }
        }
        if (pick == null) {
            noMoves++;
            if (noMoves >= 2) {
                startHint(cur);
                return Action.wait(0, "no moves: hint");
            }
            status = "Уровень: нет ходов, жду";
            return Action.wait(800, "no moves");
        }
        noMoves = 0;

        if (probeMode) {
            if (probeQueue.isEmpty()) {
                probeMode = false;
            } else {
                MoveFinder.Move pm = probeQueue.remove(probeQueue.size() - 1);
                probes++;
                pending = pm;
                pendingIsProbe = true;
                beforeGrid = Board.copyOf(cur);
                unchanged = 0;
                pendWait = 0;
                lastGrid = null;
                status = "Перебор ходов: осталось " + probeQueue.size();
                return gesture(b, pm, "probe " + pm);
            }
        }

        // Один и тот же ход подряд - признак того, что игра его не выполняет (заморожено, но кадры "качаются").
        if (pick.key().equals(lastPickKey)) {
            repeatPicks++;
        } else {
            lastPickKey = pick.key();
            repeatPicks = 0;
        }
        if (repeatPicks >= 2) {
            blacklist.add(pick.key());
            if (memOk(cur, pick)) {
                cellFails[pick.r1][pick.c1]++;
                cellFails[pick.r2][pick.c2]++;
                lockUntil[pick.r1][pick.c1] = moves + 10;
                lockUntil[pick.r2][pick.c2] = moves + 10;
            }
            failedMoves++;
            repeatPicks = 0;
            lastPickKey = "";
            lastGrid = null;
            status = "Уровень: этот ход не идёт, беру другой";
            return Action.wait(0, "repeat guard");
        }

        pending = pick;
        beforeGrid = Board.copyOf(cur);
        unchanged = 0;
        pendWait = 0;
        lastGrid = null;

        status = "Играю | ходов " + moves + " | уровней " + levels;
        return gesture(b, pick, "move " + pick);
    }

    private Action gesture(Board b, MoveFinder.Move pick, String note) {
        if (isTap(pick)) {
            taps++;
            return Action.tap((int) Math.round(b.cx(pick.c1)), (int) Math.round(b.cy(pick.r1)), 0, note);
        }
        int x1 = (int) Math.round(b.cx(pick.c1)), y1 = (int) Math.round(b.cy(pick.r1));
        int x2 = (int) Math.round(b.cx(pick.c2)), y2 = (int) Math.round(b.cy(pick.r2));
        if (mode == 0) return Action.swipe(x1, y1, x2, y2, 130, 0, note);
        if (mode == 1) return Action.swipe(x1, y1, x2, y2, 380, 0, note);
        return Action.tapTap(x1, y1, x2, y2, 0, note);
    }

    // ------------------------------------------------------------------ подсказка игры

    private int[][] hintBase;

    private void startHint(int[][] cur) {
        hintMode = true;
        hintFrames = 0;
        hintPrev = null;
        hintFirst = null;
        hintEnergy = null;
        hintBase = Board.copyOf(cur);
        pending = null;
        pendWait = 0;
        idleWait = 0;
    }

    private void endHint() {
        hintMode = false;
        hintPrev = null;
        hintEnergy = null;
        hintBase = null;
        failStreak = 0;
        noMoves = 0;
        fails = 0;
        blacklist.clear();
        blacklistBase = null;
        failedLocal.clear();
        cellFails = null;
        lockUntil = null;
        lastPickKey = "";
        repeatPicks = 0;
        lastGrid = null;
    }

    /** По 16 точек в каждой клетке: по ним видно, шевелится ли фишка (игра подсвечивает подсказку). */
    private static int[][][] sampleCells(Frame f, Board b) {
        int[][][] sig = new int[b.rows][b.cols][25];
        double[] off = {-0.4, -0.2, 0.0, 0.2, 0.4};
        for (int r = 0; r < b.rows; r++) {
            for (int c = 0; c < b.cols; c++) {
                int k = 0;
                for (double oy : off) {
                    for (double ox : off) {
                        int x = (int) Math.round(b.cx(c) + ox * b.pitch), y = (int) Math.round(b.cy(r) + oy * b.pitch);
                        x = Math.max(0, Math.min(f.w - 1, x));
                        y = Math.max(0, Math.min(f.h - 1, y));
                        sig[r][c][k++] = f.px[y * f.w + x] & 0xFFFFFF;
                    }
                }
            }
        }
        return sig;
    }

    private Action hintStep(Frame f, Board b) {
        int[][] cur = b.g;
        if (hintBase == null || hintBase.length != cur.length || hintBase[0].length != cur[0].length
                || Board.diff(hintBase, cur) > NOISE + 8) {
            endHint(); // поле изменилось само: подсказка не нужна
            return Action.wait(0, "hint: board changed");
        }
        int[][][] sig = sampleCells(f, b);
        if (hintFirst == null) hintFirst = sig;
        if (hintPrev != null) {
            if (hintEnergy == null) {
                hintEnergy = new double[b.rows][b.cols];
                hintHits = new int[b.rows][b.cols];
            }
            for (int r = 0; r < b.rows; r++) {
                for (int c = 0; c < b.cols; c++) {
                    double e = 0;
                    double e2 = 0; // отклонение от самого первого кадра: ловит и медленное свечение
                    for (int k = 0; k < 25; k++) {
                        int p = hintPrev[r][c][k], q = sig[r][c][k], z = hintFirst[r][c][k];
                        int d = Math.max(Math.abs(((p >> 16) & 255) - ((q >> 16) & 255)),
                                Math.max(Math.abs(((p >> 8) & 255) - ((q >> 8) & 255)), Math.abs((p & 255) - (q & 255))));
                        if (d >= 8) e += Math.min(d, 120);
                        int d2 = Math.max(Math.abs(((z >> 16) & 255) - ((q >> 16) & 255)),
                                Math.max(Math.abs(((z >> 8) & 255) - ((q >> 8) & 255)), Math.abs((z & 255) - (q & 255))));
                        if (d2 >= 14) e2 += Math.min(d2, 120);
                    }
                    e = Math.max(e, e2);
                    hintEnergy[r][c] += e;
                    if (e >= 30) hintHits[r][c]++;
                }
            }
        }
        hintPrev = sig;
        hintFrames++;
        status = "Подсказка игры: ищу ход (" + hintFrames + ")";
        if (hintEnergy != null && hintFrames >= HINT_MIN_FRAMES) {
            java.util.ArrayList<Double> all = new java.util.ArrayList<Double>();
            for (int r = 0; r < b.rows; r++)
                for (int c = 0; c < b.cols; c++)
                    if (Board.canSwap(cur[r][c])) all.add(hintEnergy[r][c]);
            java.util.Collections.sort(all);
            double median = all.isEmpty() ? 0 : all.get(all.size() / 2);
            MoveFinder.Move best = null;
            double bestScore = 0;
            int bestHits = 0;
            for (int r = 0; r < b.rows; r++) {
                for (int c = 0; c < b.cols; c++) {
                    for (int d = 0; d < 2; d++) {
                        int r2 = d == 0 ? r : r + 1, c2 = d == 0 ? c + 1 : c;
                        if (r2 >= b.rows || c2 >= b.cols) continue;
                        if (cur[r][c] == Board.EMPTY || cur[r2][c2] == Board.EMPTY) continue;
                        MoveFinder.Move m = new MoveFinder.Move(r, c, r2, c2, 0);
                        if (hintBad.contains(m.key())) continue;
                        int h = Math.min(hintHits[r][c], hintHits[r2][c2]);
                        double sc = Math.min(hintEnergy[r][c], hintEnergy[r2][c2]);
                        // главное - сколько кадров обе фишки шевелились (случайные блики редки), потом общая энергия
                        if (h > bestHits || (h == bestHits && sc > bestScore)) {
                            bestHits = h;
                            bestScore = sc;
                            best = m;
                        }
                    }
                }
            }
            boolean last = hintFrames >= HINT_MAX_FRAMES;
            boolean ok = best != null && (last ? (bestScore >= 60 && bestScore >= 1.5 * median && bestHits >= 2)
                    : (bestScore >= 100 && bestScore >= 2.0 * median && bestHits >= 3));
            if (ok) {
                hintsUsed++;
                MoveFinder.Move pick = best;
                hintMode = false;
                hintPrev = null;
                hintEnergy = null;
                hintHits = null;
                hintBase = null;
                failStreak = 0;
                pending = pick;
                pendingIsHint = true;
                beforeGrid = Board.copyOf(cur);
                unchanged = 0;
                pendWait = 0;
                lastGrid = null;
                status = "Ход по подсказке игры";
                return gesture(b, pick, "hint move " + pick);
            }
        }
        if (hintFrames >= HINT_MAX_FRAMES) {
            // подсказку не нашли: переходим к перебору всех соседних пар
            int[][] snap = Board.copyOf(cur);
            endHint();
            startProbe(snap);
            status = "Подсказка не найдена: пробую ходы по очереди";
            return Action.wait(0, "hint: none, probing");
        }
        return Action.wait(0, "hint: watching");
    }
}
