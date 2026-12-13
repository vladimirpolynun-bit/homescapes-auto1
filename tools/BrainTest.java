import com.homebot.core.*;
import com.homebot.core.Frame;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.*;
import java.util.List;

/**
 * 1) Мозг на реальных скриншотах: какое действие выбирает на каждом экране.
 * 2) Независимость от разрешения (масштабированные скриншоты).
 * 3) Полный цикл на синтетическом экране: карта -> головоломка -> карта -> уровень -> играть -> ... -> карта,
 *    в том числе когда игра не принимает быстрые свайпы.
 */
public class BrainTest {
    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  OK   " : "  FAIL ") + what);
        if (!ok) failures++;
    }

    static Frame load(String path) throws Exception {
        BufferedImage img = ImageIO.read(new File(path));
        return fromImage(img);
    }

    static Frame fromImage(BufferedImage img) {
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        img.getRGB(0, 0, w, h, px, 0, w);
        return new Frame(px, w, h);
    }

    static BufferedImage scale(BufferedImage src, int w, int h) {
        BufferedImage out = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = out.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g.drawImage(src, 0, 0, w, h, null);
        g.dispose();
        return out;
    }

    // ======================= синтетический экран =======================
    static final Color TILE = new Color(154, 175, 222), LINE = new Color(166, 186, 223);
    static final Color[] PIECE = {new Color(205, 40, 40), new Color(250, 215, 20), new Color(30, 170, 50),
            new Color(240, 40, 200), new Color(40, 100, 230)};

    enum Mode { LEVEL, MAP, POPUP_PUZZLE, POPUP_LEVEL }

    static class SimEnv {
        final Random rnd = new Random(7);
        Mode mode = Mode.MAP;
        int[][] board;
        final int R = 9, C = 9;
        final double X0 = 732, Y0 = 54, P = 108;
        List<int[][]> queue = new ArrayList<>();
        int levelMoves, goalMoves = 25;
        boolean firstPuzzle = true;
        int levelsDone = 0;
        int minSwipeMs;     // свайпы быстрее этого игра игнорирует
        boolean allowSwipe = true;
        int rejected = 0, accepted = 0;
        boolean jiggle = false;
        boolean[][] frozen = new boolean[9][9];
        int frozenRejects = 0;
        int freezeCount = 0;
        boolean showIce = false;   // false: замороженная фишка выглядит как обычная (худший случай для бота)
        int maxSwipeMs = 100000;   // свайпы длиннее считаются удержанием и игнорируются
        boolean allowTap = true;   // два тапа подряд игрой не принимаются, если false
        boolean shake = false;     // отказ в обмене сопровождается покачиванием (меняются 3-5 соседних клеток на пару кадров)
        double simMs = 0;
        boolean falseCoin = false; // золото в слоте ходов на обычном уровне (ложный признак конца)
        boolean tapBoosters = false; // бустер срабатывает от нажатия
        int boosterTaps = 0;
        boolean hideHint = false;  // подсказку игра не показывает вообще
        boolean weakHint = false;  // слабая подсказка плюс мерцание на других клетках
        boolean onlyHint = false;  // игра принимает только ход, который сама подсвечивает
        int idleFrames = 0;
        int[] hintPair = null;

        SimEnv(int minSwipeMs, boolean allowSwipe) {
            this.minSwipeMs = minSwipeMs;
            this.allowSwipe = allowSwipe;
        }

        void newLevel() {
            board = MoveSimTest.randomBoard(rnd, R, C, true, true);
            frozen = new boolean[R][C];
            if (freezeCount > 0) {
                int placed = 0;
                while (placed < freezeCount) {
                    int rr = rnd.nextInt(R), cc = rnd.nextInt(C);
                    if (board[rr][cc] >= 0 && !frozen[rr][cc]) {
                        frozen[rr][cc] = true;
                        placed++;
                    }
                }
            }
            queue.clear();
            queue.add(board);
            levelMoves = 0; hintPair = null; idleFrames = 0;
        }

        Frame render() {
            BufferedImage img = new BufferedImage(2400, 1080, BufferedImage.TYPE_INT_RGB);
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setColor(new Color(120, 90, 70));
            g.fillRect(0, 0, 2400, 1080);
            if (mode == Mode.LEVEL) {
                g.setColor(new Color(193, 64, 58));
                g.fillRect(90, 300, 300, 600);
                g.fillRect(2060, 40, 240, 1000);
                g.setColor(falseCoin ? new Color(235, 175, 40) : Color.WHITE); // цифры счётчика ходов
                g.fillRect(150, 780, 160, 80);
                int[][] b = queue.size() > 1 ? queue.remove(0) : queue.get(0);
                if (jiggle) {
                    b = copy(b);
                    for (int k = 0; k < 2; k++) {
                        int rr = rnd.nextInt(R), cc = rnd.nextInt(C);
                        if (b[rr][cc] >= 0) b[rr][cc] = (b[rr][cc] + 1 + rnd.nextInt(4)) % 5;
                    }
                }
                drawBoard(g, b);
                if (weakHint) {
                    Random sr = new Random(idleFrames * 31L + 7);
                    for (int k = 0; k < 3; k++) {
                        int cx = (int) (X0 + (sr.nextInt(C) + 0.5) * P), cy = (int) (Y0 + (sr.nextInt(R) + 0.5) * P);
                        g.setColor(new Color(255, 255, 255, 45));
                        g.fillOval(cx - 30, cy - 30, 60, 60);
                    }
                }
                if (onlyHint) {
                    if (queue.size() <= 1) idleFrames++; else idleFrames = 0;
                    if (!hideHint && idleFrames >= 3 && queue.size() <= 1) {
                        if (hintPair == null) hintPair = findHint();
                        if (hintPair != null && idleFrames % 2 == 0) {
                            for (int k = 0; k < 2; k++) {
                                int cx = (int) (X0 + (hintPair[2 * k + 1] + 0.5) * P), cy = (int) (Y0 + (hintPair[2 * k] + 0.5) * P);
                                g.setColor(new Color(255, 255, 255, weakHint ? 70 : 230));
                                g.fillOval(cx - 40, cy - 40, 80, 80);
                            }
                        }
                    }
                }
            } else if (mode == Mode.MAP) {
                g.setColor(new Color(100, 160, 60));
                g.fillRect(0, 0, 2400, 1080);
                g.setColor(new Color(30, 230, 10));
                g.fillRect(2200, 30, 110, 70);
                g.fillRect(2130, 890, 170, 160);
            } else {
                g.setColor(new Color(20, 20, 20));
                g.fillRect(0, 0, 2400, 1080);
                g.setColor(new Color(250, 230, 220));
                g.fillRect(760, 120, 880, 760);
                if (mode == Mode.POPUP_PUZZLE) {
                    g.setColor(new Color(30, 150, 255));
                    g.fillRect(870, 900, 300, 100);
                    g.setColor(new Color(30, 220, 10));
                    g.fillRect(1230, 900, 310, 100);
                } else {
                    g.setColor(new Color(30, 220, 10));
                    g.fillRect(970, 880, 470, 130);
                }
            }
            g.dispose();
            return fromImage(img);
        }

        void drawBoard(Graphics2D g, int[][] b) {
            g.setColor(new Color(116, 133, 177));
            g.fillRoundRect((int) X0 - 20, (int) Y0 - 14, (int) (C * P) + 40, (int) (R * P) + 28, 30, 30);
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int x = (int) (X0 + c * P), y = (int) (Y0 + r * P);
                    g.setColor(LINE);
                    g.fillRect(x - 6, y - 6, (int) P + 12, (int) P + 12);
                    g.setColor(TILE);
                    g.fillRoundRect(x + 4, y + 4, (int) P - 8, (int) P - 8, 18, 18);
                }
            }
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int t = b[r][c];
                    int cx = (int) (X0 + (c + 0.5) * P), cy = (int) (Y0 + (r + 0.5) * P);
                    if (t >= 0) {
                        g.setColor(PIECE[t % PIECE.length]);
                        g.fillOval(cx - 46, cy - 46, 92, 92);
                        g.setColor(new Color(255, 255, 255, 120));
                        g.fillOval(cx - 26, cy - 34, 30, 18);
                        if (frozen[r][c] && showIce) {
                            g.setColor(new Color(190, 235, 255, 150));
                            g.fillOval(cx - 46, cy - 46, 92, 92);
                        }
                    } else if (t == Board.SPECIAL) {
                        g.setColor(new Color(130, 60, 200));
                        g.fillOval(cx - 44, cy - 44, 88, 88);
                        g.setColor(new Color(250, 220, 40));
                        g.fillRect(cx - 40, cy - 6, 80, 12);
                    } else if (t == Board.BLOCK) {
                        g.setColor(new Color(241, 209, 136));
                        g.fillRect((int) (X0 + c * P), (int) (Y0 + r * P), (int) P, (int) P);
                    }
                }
            }
        }

        int[] cellAt(int x, int y) {
            int c = (int) Math.floor((x - X0) / P), r = (int) Math.floor((y - Y0) / P);
            if (r < 0 || c < 0 || r >= R || c >= C) return null;
            return new int[]{r, c};
        }

        void apply(Brain.Action a) {
            switch (a.kind) {
                case WAIT:
                    return;
                case TAP:
                    onTap(a.x1, a.y1);
                    return;
                case SWIPE:
                    if (mode == Mode.LEVEL) {
                        if (!allowSwipe || a.durationMs < minSwipeMs || a.durationMs > maxSwipeMs) {
                            rejected++;
                            return;
                        }
                        trySwap(cellAt(a.x1, a.y1), cellAt(a.x2, a.y2));
                    }
                    return;
                case TAPTAP:
                    if (mode == Mode.LEVEL) {
                        if (!allowTap) {
                            rejected++;
                            return;
                        }
                        trySwap(cellAt(a.x1, a.y1), cellAt(a.x2, a.y2));
                    }
                    return;
            }
        }

        void onTap(int x, int y) {
            if (mode == Mode.LEVEL && tapBoosters) {
                int[] ce = cellAt(x, y);
                if (ce != null && board[ce[0]][ce[1]] == Board.SPECIAL) {
                    int[][] work = copy(board);
                    for (int dr = -1; dr <= 1; dr++)
                        for (int dc = -1; dc <= 1; dc++) {
                            int rr = ce[0] + dr, cc = ce[1] + dc;
                            if (rr >= 0 && cc >= 0 && rr < R && cc < C && work[rr][cc] != Board.SPECIAL) work[rr][cc] = rnd.nextInt(5);
                    }
                    work[ce[0]][ce[1]] = rnd.nextInt(5);
                    MoveSimTest.resolve(work, rnd);
                    queue.clear();
                    queue.add(work);
                    accepted++;
                    boosterTaps++;
                    return;
                }
            }
            if (mode == Mode.MAP && x > 2130 && y > 890) {
                mode = firstPuzzle ? Mode.POPUP_PUZZLE : Mode.POPUP_LEVEL;
            } else if (mode == Mode.POPUP_PUZZLE && x >= 870 && x <= 1170 && y >= 900 && y <= 1000) {
                firstPuzzle = false;
                mode = Mode.MAP;
            } else if (mode == Mode.POPUP_LEVEL && x >= 970 && x <= 1440 && y >= 880 && y <= 1010) {
                mode = Mode.LEVEL;
                newLevel();
            }
        }

        int[] findHint() {
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int[][] d = new int[][]{{r, c + 1}, {r + 1, c}};
                    for (int[] q : d) {
                        if (q[0] >= R || q[1] >= C) continue;
                        int ta = board[r][c], tb = board[q[0]][q[1]];
                        if (ta < 0 || tb < 0 || ta == tb) continue;
                        int[][] w = copy(board);
                        w[r][c] = tb;
                        w[q[0]][q[1]] = ta;
                        if (MoveSimTest.resolve(w, new Random(1))) return new int[]{r, c, q[0], q[1]};
                    }
                }
            }
            return null;
        }

        void trySwap(int[] a, int[] b) {
            if (a == null || b == null) return;
            if (onlyHint) {
                if (hintPair == null) hintPair = findHint();
                boolean match = hintPair != null
                        && ((a[0] == hintPair[0] && a[1] == hintPair[1] && b[0] == hintPair[2] && b[1] == hintPair[3])
                        || (b[0] == hintPair[0] && b[1] == hintPair[1] && a[0] == hintPair[2] && a[1] == hintPair[3]));
                if (!match) {
                    int[][] cur2 = copy(board);
                    queue.clear();
                    queue.add(board);
                    frozenRejects++;
                    return;
                }
                hintPair = null;
                idleFrames = 0;
            }
            if (Math.abs(a[0] - b[0]) + Math.abs(a[1] - b[1]) != 1) return;
            int ta = board[a[0]][a[1]], tb = board[b[0]][b[1]];
            if (frozen[a[0]][a[1]] || frozen[b[0]][b[1]]) {
                frozenRejects++;
                queue.clear();
                if (shake) {
                    int[][] sh = copy(board);
                    for (int k = 0; k < 4; k++) {
                        int rr = rnd.nextInt(R), cc = rnd.nextInt(C);
                        if (sh[rr][cc] >= 0) sh[rr][cc] = (sh[rr][cc] + 1) % 5;
                    }
                    queue.add(sh);
                    queue.add(sh);
                }
                queue.add(board); // игра чуть качает фишку, но обмена нет
                return;
            }
            if (!Board.canSwap(ta) || !Board.canSwap(tb) || (ta >= 0 && ta == tb)) return;
            int[][] cur = copy(board);
            cur[a[0]][a[1]] = tb;
            cur[b[0]][b[1]] = ta;
            int[][] work = copy(cur);
            boolean ok = MoveSimTest.resolve(work, rnd) || ta == Board.SPECIAL || tb == Board.SPECIAL;
            if (ta == Board.SPECIAL || tb == Board.SPECIAL) {
                // бустер: в симуляторе просто чистим бустер и пару клеток
                work = copy(cur);
                work[a[0]][a[1]] = rnd.nextInt(5);
                work[b[0]][b[1]] = rnd.nextInt(5);
                MoveSimTest.resolve(work, rnd);
            }
            queue.clear();
            if (!ok) {
                queue.add(cur);                   // показали обмен
                queue.add(board);                 // вернули назад
                return;
            }
            accepted++;
            for (int rr = 0; rr < R; rr++) {
                for (int cc = 0; cc < C; cc++) {
                    if (!frozen[rr][cc]) continue;
                    boolean near = false;
                    int[][] nb = {{rr - 1, cc}, {rr + 1, cc}, {rr, cc - 1}, {rr, cc + 1}};
                    for (int[] q : nb) {
                        if (q[0] >= 0 && q[1] >= 0 && q[0] < R && q[1] < C && work[q[0]][q[1]] != cur[q[0]][q[1]]) near = true;
                    }
                    if (near && rnd.nextInt(2) == 0) frozen[rr][cc] = false; // лёд тает после совпадения рядом
                }
            }
            // кадры: обмен -> дыры над убранными (падение) -> итог
            int[][] holes = copy(cur);
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    if (holes[r][c] >= 0 && work[r][c] != cur[r][c] && rnd.nextInt(3) == 0) holes[r][c] = Board.EMPTY;
                }
            }
            queue.add(cur);
            queue.add(holes);
            queue.add(work);
            board = work;
            levelMoves++;
            if (levelMoves >= goalMoves) {
                queue.add(work);
                mode = Mode.MAP;
                levelsDone++;
            }
        }

        static int[][] copy(int[][] g) {
            int[][] o = new int[g.length][];
            for (int i = 0; i < g.length; i++) o[i] = g[i].clone();
            return o;
        }
    }

    static Brain[] fzBrain = new Brain[1];

    static void runCycle(String title, SimEnv env, int levelsWanted, int maxIter) {
        Brain brain = new Brain(99);
        fzBrain[0] = brain;
        int iter = 0;
        Map<String, Integer> notes = new TreeMap<>();
        while (env.levelsDone < levelsWanted && iter < maxIter) {
            Frame f = env.render();
            Brain.Action a = brain.next(f);
            notes.merge(a.kind.name(), 1, Integer::sum);
            double gest = a.kind == Brain.Kind.WAIT ? 0 : (a.kind == Brain.Kind.TAPTAP ? 290 : Math.max(60, a.durationMs));
            env.simMs += Math.max(345, 100 + gest + a.waitMs); // 345 мс - минимальный интервал скриншотов Android
            env.apply(a);
            iter++;
        }
        System.out.println(title + ": SIM-TIME=" + String.format("%.1f", env.simMs / 1000.0) + "s per-move=" + String.format("%.2f", env.simMs / 1000.0 / Math.max(1, env.accepted)) + "s iterations=" + iter + " levelsDone=" + env.levelsDone + " accepted=" + env.accepted
                + " rejectedSwipes=" + env.rejected + " brain.moves=" + brain.moves() + " brain.failed=" + brain.failedMoves()
                + " actions=" + notes);
        check(env.levelsDone >= levelsWanted, title + ": прошёл " + levelsWanted + " уровней подряд без застревания");
    }

    static BufferedImage copyImg(BufferedImage src) {
        BufferedImage o = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D g = o.createGraphics();
        g.drawImage(src, 0, 0, null);
        g.dispose();
        return o;
    }

    static Frame flashFrame() {
        BufferedImage im = new BufferedImage(2400, 1080, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = im.createGraphics();
        g.setPaint(new GradientPaint(0, 0, new Color(250, 240, 200), 2400, 1080, new Color(200, 170, 120)));
        g.fillRect(0, 0, 2400, 1080);
        g.dispose();
        return fromImage(im);
    }

    static void robustness(String dir) throws Exception {
        System.out.println("== Устойчивость: другие раскладки, эффекты, поиск кнопки ==");
        String[] levels = {"14132.jpg", "14133.jpg"};
        for (String name : levels) {
            BufferedImage orig = ImageIO.read(new File(dir + "/" + name));
            // а) панель целей слева закрыта большой кремовой карточкой (много целей)
            BufferedImage a = copyImg(orig);
            Graphics2D g = a.createGraphics();
            g.setColor(new Color(250, 230, 200));
            g.fillRect(100, 330, 290, 560);
            g.dispose();
            check(Vision.classify(fromImage(a)) == Vision.Screen.LEVEL, name + ": большая панель целей слева - всё равно уровень");
            // б) поле целиком закрыто вспышкой/эффектом
            BufferedImage b = copyImg(orig);
            g = b.createGraphics();
            g.setColor(new Color(255, 250, 230));
            g.fillRect(560, 20, 1300, 1040);
            g.dispose();
            check(Vision.classify(fromImage(b)) == Vision.Screen.LEVEL, name + ": поле закрыто вспышкой - всё равно уровень");
            // в) всё поле заполнено коробками (почти нет клеток-плиток)
            BufferedImage c = copyImg(orig);
            g = c.createGraphics();
            g.setColor(new Color(241, 171, 70));
            g.fillRect(600, 30, 1230, 1020);
            g.dispose();
            check(Vision.classify(fromImage(c)) == Vision.Screen.LEVEL, name + ": поле из одних коробок - всё равно уровень");
        }
        // г) зелёная кнопка: находится на окнах и не путается с зелёными чашками на поле
        int[] bp = Vision.findGreenButton(load(dir + "/14131.jpg"));
        check(bp != null && Math.abs(bp[0] - 1200) < 150 && Math.abs(bp[1] - 945) < 70, "окно уровня: зелёная кнопка найдена " + (bp == null ? "null" : bp[0] + "," + bp[1]));
        int[] pp = Vision.findGreenButton(load(dir + "/14135.jpg"));
        check(pp != null && Math.abs(pp[0] - 1385) < 150 && Math.abs(pp[1] - 945) < 70, "головоломка: зелёная кнопка 'Играть' найдена " + (pp == null ? "null" : pp[0] + "," + pp[1]));
        check(Vision.findGreenButton(load(dir + "/14133.jpg")) == null, "поле с зелёными чашками: кнопкой не считается");
        check(Vision.findGreenButton(load(dir + "/14132.jpg")) == null, "поле 14132: кнопкой не считается");

        // д) вспышка во время игры: бот ждёт и не тапает; уровень доигрывается дальше
        {
            SimEnv env = new SimEnv(0, true);
            Brain brain = new Brain(5);
            Frame flash = flashFrame();
            boolean injected = false;
            int iter = 0, tapsDuringFlash = 0;
            while (env.levelsDone < 2 && iter < 6000) {
                if (!injected && brain.moves() >= 4 && env.mode == Mode.LEVEL) {
                    injected = true;
                    for (int k = 0; k < 5; k++) {
                        Brain.Action fa = brain.next(flash);
                        if (fa.kind != Brain.Kind.WAIT) tapsDuringFlash++;
                    }
                }
                Brain.Action a = brain.next(env.render());
                env.apply(a);
                iter++;
            }
            check(injected && tapsDuringFlash == 0, "вспышка на 5 кадров (около 2 с) посреди уровня: бот не тапает наугад (тапов: " + tapsDuringFlash + ")");
            check(env.levelsDone >= 2, "после вспышки бот продолжил и прошёл уровни (" + env.levelsDone + ")");
        }
        // е) а если непонятный экран держится долго - бот всё же начинает действовать (не зависает навсегда)
        {
            SimEnv env = new SimEnv(0, true);
            Brain brain = new Brain(6);
            int iter = 0;
            while (brain.moves() < 4 && iter < 3000) {
                env.apply(brain.next(env.render()));
                iter++;
            }
            Frame flash = flashFrame();
            boolean acted = false;
            for (int k = 0; k < 40; k++) {
                if (brain.next(flash).kind != Brain.Kind.WAIT) {
                    acted = true;
                    break;
                }
            }
            check(acted, "долгий непонятный экран: бот через несколько секунд пробует нажимать кнопки");
        }
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        robustness(dir);

        // ---- 1) реальные скриншоты
        System.out.println("== Реальные скриншоты ==");
        {
            Brain b = new Brain(1);
            Brain.Action a = b.next(load(dir + "/14135.jpg"));
            System.out.println("14135 (головоломка): " + a);
            check(a.kind == Brain.Kind.TAP && Math.abs(a.x1 - 1020) < 15 && Math.abs(a.y1 - 945) < 15, "на головоломке жмёт 'Пропустить'");

            b = new Brain(1);
            a = b.next(load(dir + "/14131.jpg"));
            System.out.println("14131 (окно уровня): " + a);
            check(a.kind == Brain.Kind.TAP && Math.abs(a.x1 - 1200) < 15 && Math.abs(a.y1 - 945) < 15, "на окне уровня жмёт 'Играть'");

            b = new Brain(1);
            a = b.next(load(dir + "/14130.jpg"));
            System.out.println("14130 (карта): " + a);
            check(a.kind == Brain.Kind.TAP && a.x1 > 2100 && a.y1 > 900, "на карте жмёт кнопку уровня справа внизу");

            b = new Brain(1);
            a = b.next(load(dir + "/14134.jpg"));
            System.out.println("14134 (карта с анимацией наград): " + a);
            check(a.kind == Brain.Kind.TAP && a.x1 > 2100 && a.y1 > 900, "на карте с анимацией тоже жмёт (пропуск анимации)");

            b = new Brain(1);
            Frame lf = load(dir + "/14132.jpg");
            Brain.Action a1 = b.next(lf);
            Brain.Action a2 = b.next(lf);
            Brain.Action a3 = b.next(lf);
            System.out.println("14132 (уровень): 1) " + a1 + "\n                 2) " + a2 + "\n                 3) " + a3);
            check(a1.kind == Brain.Kind.WAIT, "первый кадр уровня: ждёт стабилизации");
            check(a3.kind == Brain.Kind.SWIPE || a2.kind == Brain.Kind.SWIPE, "на стабильном поле делает свайп");
        }

        // ---- 2) масштабирование
        System.out.println("== Другие разрешения ==");
        int[][] sizes = {{1920, 864}, {3200, 1440}, {1600, 720}};
        String[] names = {"14130.jpg", "14131.jpg", "14132.jpg", "14135.jpg"};
        String[] expect = {"MAP", "POPUP_LEVEL", "LEVEL", "POPUP_PUZZLE"};
        BufferedImage orig132 = ImageIO.read(new File(dir + "/14132.jpg"));
        Board ref = Vision.parseBoard(fromImage(orig132));
        for (int[] sz : sizes) {
            for (int i = 0; i < names.length; i++) {
                BufferedImage im = scale(ImageIO.read(new File(dir + "/" + names[i])), sz[0], sz[1]);
                Frame f = fromImage(im);
                check(Vision.classify(f).name().equals(expect[i]), sz[0] + "x" + sz[1] + " " + names[i] + " -> " + expect[i]);
            }
            Board b = Vision.parseBoard(fromImage(scale(orig132, sz[0], sz[1])));
            boolean same = b != null && b.rows == ref.rows && b.cols == ref.cols;
            int nutDiff = 0;
            if (same) {
                for (int r = 0; r < ref.rows && same; r++) {
                    for (int c = 0; c < ref.cols; c++) {
                        int x = ref.g[r][c], y = b.g[r][c];
                        if (Board.isObstacle(x) && Board.isObstacle(y)) {
                            if (x != y) nutDiff++;       // тип препятствия может чуть отличаться
                        } else if (x != y) {
                            same = false;                // фишки, бустеры и пустые клетки обязаны совпасть
                            break;
                        }
                    }
                }
                if (nutDiff > 3) same = false;
            }
            check(same, sz[0] + "x" + sz[1] + " поле 14132 разобрано так же, как в оригинале");
            if (!same && b != null) System.out.print(b.dump());
        }

        // ---- 3) полный цикл
        System.out.println("== Полный цикл на синтетическом экране ==");
        runCycle("свайпы принимаются", new SimEnv(0, true), 6, 6000);
        runCycle("игра игнорирует быстрые свайпы (<300мс)", new SimEnv(300, true), 4, 9000);
        runCycle("игра не принимает свайпы вообще (только тап-тап)", new SimEnv(0, false), 4, 12000);
        // замороженные фишки: игра их не двигает; медленные свайпы и tap-tap игра не принимает вообще
        SimEnv fz = new SimEnv(0, true);
        fz.freezeCount = 8;
        fz.maxSwipeMs = 200;
        fz.allowTap = false;
        runCycle("замороженные фишки (8 на уровень), принимаются только быстрые свайпы", fz, 5, 12000);
        SimEnv fz2 = new SimEnv(0, true);
        fz2.freezeCount = 20;
        fz2.maxSwipeMs = 200;
        fz2.allowTap = false;
        runCycle("очень много замороженных (20 на уровень)", fz2, 4, 20000);
        System.out.println("   отказов из-за заморозки: " + fz.frozenRejects + ", способ жеста в конце: " + fzBrain[0].mode());
        check(fz.frozenRejects <= 25, "заморозка: отказов не больше 25 (было 40 без памяти о фишках), сейчас " + fz.frozenRejects);
        check(fzBrain[0].mode() == 0, "заморозка не заставила бота сменить рабочий жест на нерабочий");
        SimEnv fz3 = new SimEnv(0, true);
        fz3.freezeCount = 10;
        fz3.shake = true;
        fz3.maxSwipeMs = 200;
        fz3.allowTap = false;
        runCycle("замороженные фишки, игра при отказе качает поле (3-5 клеток меняются)", fz3, 5, 15000);
        check(fz3.frozenRejects <= 40, "качание поля не вызывает бесконечных повторов: отказов " + fz3.frozenRejects);
        SimEnv jg = new SimEnv(0, true);
        jg.jiggle = true;
        SimEnv fc = new SimEnv(0, true);
        fc.falseCoin = true;
        runCycle("ложные монеты в слоте ходов на обычном уровне", fc, 3, 6000);
        check(fzBrain[0].vetoes() > 0, "ложный конец уровня опровергнут: " + fzBrain[0].vetoes());
        SimEnv tbE = new SimEnv(0, true);
        tbE.tapBoosters = true;
        runCycle("бустеры нажимаются тапом", tbE, 3, 12000);
        check(tbE.boosterTaps > 3 && fzBrain[0].taps() > 3, "бот нажимает на бустеры: " + tbE.boosterTaps);
        SimEnv hh = new SimEnv(0, true);
        hh.onlyHint = true;
        hh.hideHint = true;
        runCycle("подсказки не видно совсем: бот перебирает пары", hh, 1, 30000);
        check(fzBrain[0].probes() > 5, "перебор пар сработал: " + fzBrain[0].probes());
        SimEnv oh = new SimEnv(0, true);
        oh.onlyHint = true;
        oh.weakHint = true;
        runCycle("игра принимает только свой ход-подсказку", oh, 2, 20000);
        check(fzBrain[0].hintsUsed() > 10, "ходы по подсказке игры использованы: " + fzBrain[0].hintsUsed());
        runCycle("подсказки игры дёргают фишки (шум в кадрах)", jg, 6, 9000);

        // Регрессия: уровень с травой (ковёр) и порталами; размер сетки между кадрами меняется - не должно быть исключений.
        {
            Frame grass = load(dir + "/14509.jpg");
            Frame other = load(dir + "/14132.jpg");
            Brain gb = new Brain(5);
            boolean ok = true;
            try {
                for (int i = 0; i < 60; i++) {
                    Frame f = (i % 7 < 4) ? grass : other;
                    gb.next(f);
                }
            } catch (Throwable t) {
                ok = false;
                t.printStackTrace(System.out);
            }
            check(ok, "уровень с травой и смена размера сетки между кадрами: без исключений");
            check(Vision.classify(grass) == Vision.Screen.LEVEL, "уровень с травой распознан как уровень");
            Board gbd = Vision.parseBoard(grass);
            check(gbd != null && gbd.g.length >= 8 && gbd.g[0].length >= 10, "поле с травой разобрано (>=8 строк, >=10 столбцов)");
        }
        // Конец уровня: монеты на месте счётчика ходов. Играющие кадры не должны давать ложных срабатываний.
        {
            String[] lv = {"14132.jpg", "14133.jpg", "14509.jpg"};
            for (String n : lv) {
                Frame f = load(dir + "/" + n);
                check(!Vision.coinsInMoves(f), "нет монет в игровом кадре " + n + " (" + Vision.metrics(f) + ")");
            }
            for (String n : new String[]{"14130.jpg", "14131.jpg", "14134.jpg", "14135.jpg"}) {
                Frame f = load(dir + "/" + n);
                Brain tb = new Brain(3);
                Brain.Action a = tb.next(f);
                check(!a.note.contains("finish"), "карта/окно не принимается за конец уровня: " + n);
            }
            // Синтетика: рисуем золотые монеты на месте счётчика ходов в живом кадре.
            Frame base = load(dir + "/14132.jpg");
            int[] px = base.px.clone();
            Frame coin = new Frame(px, base.w, base.h);
            int cx0 = coin.x(150), cy0 = coin.y(790), rad = coin.x(32);
            for (int k = 0; k < 3; k++) {
                int ccx = cx0 + k * coin.x(75);
                for (int y = cy0 - rad; y <= cy0 + rad; y++)
                    for (int x = ccx - rad; x <= ccx + rad; x++)
                        if ((x - ccx) * (x - ccx) + (y - cy0) * (y - cy0) <= rad * rad)
                            px[y * coin.w + x] = 0xFFFFC030;
            }
            check(Vision.coinsInMoves(coin), "монеты на месте ходов распознаны (" + Vision.metrics(coin) + ")");
            check(Vision.classify(coin) == Vision.Screen.LEVEL, "кадр с монетами всё ещё уровень");
            Brain cb = new Brain(7);
            cb.forceMovesThisLevelForTest(5);
            for (int i = 0; i < 4; i++) cb.next(base); // сыграли пару ходов
            int movesBefore = cb.moves();
            boolean tapped = false, moved = false;
            for (int i = 0; i < 7; i++) {
                Brain.Action a = cb.next(coin);
                if (a.note.contains("finish")) tapped = true;
                if (a.note.startsWith("move")) moved = true;
            }
            check(tapped && !moved, "на экране с монетами бот только тапает, ходов не делает");
            // Потом пришла карта: возвращается в обычный режим и сразу кликает уровень.
            Frame map = load(dir + "/14130.jpg");
            Brain.Action ma = null;
            for (int i = 0; i < 4; i++) ma = cb.next(map);
            check(ma != null && ma.note.contains("map") || ma.note.contains("level") || ma.note.contains("tap"),
                    "после монет и карты бот снова работает: " + ma.note);
        }
        // Сцена с Остином после уровня: полноэкранная картинка без интерфейса.
        {
            for (String n : new String[]{"14132.jpg", "14133.jpg", "14509.jpg", "14130.jpg", "14131.jpg", "14134.jpg", "14135.jpg"}) {
                check(!Vision.fullScene(load(dir + "/" + n)), "обычный экран не считается сценой: " + n);
            }
            int w = 2400, h = 1080;
            int[] px = new int[w * h];
            for (int y = 0; y < h; y++)
                for (int x = 0; x < w; x++)
                    px[y * w + x] = 0xFF000000 | (((x * 3 + y) & 63) + 20) << 16 | ((((x / 60 + y / 60) & 1) * 150 + 40) << 8) | (((x / 5) & 127) + 70);
            Frame scene = new Frame(px, w, h);
            check(Vision.classify(scene) == Vision.Screen.UNKNOWN && Vision.fullScene(scene), "полноэкранная сцена распознана как сцена");
            Brain sb = new Brain(11);
            sb.forceMovesThisLevelForTest(5);
            for (int i = 0; i < 4; i++) sb.next(load(dir + "/14132.jpg"));
            int tapsOk = 0;
            for (int i = 0; i < 5; i++) {
                Brain.Action a = sb.next(scene);
                if (a.note.contains("finish scene") && a.waitMs == 0) tapsOk++;
            }
            check(tapsOk == 5, "сцену после уровня бот тапает сразу, без ожидания: " + tapsOk + " из 5");
        }
        // Настоящая иконка монеты (с домиком) на месте счётчика ходов: тап в центр на ЛЮБОМ экране, пока монета видна.
        {
            BufferedImage coinImg = ImageIO.read(new File(dir + "/14547.jpg"));
            String[] bases = {"14132.jpg", "14509.jpg"};
            for (String bn : bases) {
                BufferedImage bi = ImageIO.read(new File(dir + "/" + bn));
                Graphics2D g2 = bi.createGraphics();
                g2.drawImage(coinImg, 130, 765, 110, 93, null);
                g2.dispose();
                int[] px = new int[bi.getWidth() * bi.getHeight()];
                bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), px, 0, bi.getWidth());
                Frame withCoin = new Frame(px, bi.getWidth(), bi.getHeight());
                check(Vision.coinsInMoves(withCoin), "настоящая монета распознана на " + bn + " (" + Vision.metrics(withCoin) + ")");
                // затемняем верх и убираем панели, чтобы экран перестал быть "уровнем" (анимация конца уровня)
                int[] px2 = px.clone();
                for (int y = 0; y < bi.getHeight(); y++)
                    for (int x = 600; x < bi.getWidth(); x++) px2[y * bi.getWidth() + x] = 0xFF405070;
                Frame animating = new Frame(px2, bi.getWidth(), bi.getHeight());
                Brain eb = new Brain(21);
            eb.forceMovesThisLevelForTest(5);
                int tapped = 0;
                for (int i = 0; i < 6; i++) {
                    Brain.Action a = eb.next(animating);
                    if (a.note.contains("finish animation") && a.waitMs == 0) tapped++;
                }
                check(tapped == 6, "монета видна на неигровом экране: бот тапает каждый кадр (" + tapped + " из 6, экран " + Vision.classify(animating) + ")");
            }
        }
        // Цифры ходов исчезли (заменены монетами неизвестного вида): бот всё равно понимает, что уровень пройден.
        {
            for (String n : new String[]{"14132.jpg", "14133.jpg", "14509.jpg", "14550.jpg"}) {
                check(!Vision.countGone(load(dir + "/" + n)), "счётчик ходов на месте в игровом кадре " + n);
            }
            BufferedImage bi = ImageIO.read(new File(dir + "/14550.jpg"));
            Graphics2D g2 = bi.createGraphics();
            g2.setColor(new Color(190, 50, 50));
            g2.fillRect(105, 755, 300, 160);
            g2.dispose();
            int[] px = new int[bi.getWidth() * bi.getHeight()];
            bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), px, 0, bi.getWidth());
            Frame gone = new Frame(px, bi.getWidth(), bi.getHeight());
            check(Vision.countGone(gone) && Vision.classify(gone) == Vision.Screen.LEVEL, "пустой слот ходов распознан на экране уровня");
            Brain gb2 = new Brain(31);
            gb2.forceMovesThisLevelForTest(5);
            int taps = 0, mv = 0;
            for (int i = 0; i < 8; i++) {
                Brain.Action a = gb2.next(gone);
                if (a.note.contains("finish animation")) taps++;
                if (a.note.startsWith("move")) mv++;
            }
            check(taps >= 6 && mv == 0, "слот ходов пуст: бот тапает в центр, ходов не делает (тапов " + taps + ")");
        }
        // Почти пройденный уровень: на поле осталась пара фишек, линий решётки нет. Бот должен продолжать играть.
        {
            Frame lv = load(dir + "/14132.jpg");
            Board full = Vision.parseBoard(lv);
            int[] px = lv.px.clone();
            Frame cl = new Frame(px, lv.w, lv.h);
            int fill = lv.px[(int) (full.cy(0) - full.pitch * 0.39) * lv.w + (int) (full.cx(0) - full.pitch * 0.39)];
            int keepR = full.rows / 2, keepC = full.cols / 2;
            for (int r = 0; r < full.rows; r++)
                for (int c = 0; c < full.cols; c++) {
                    if (r == keepR && (c == keepC || c == keepC + 1)) continue;
                    for (int y = (int) (full.cy(r) - full.pitch / 2) - 4; y <= full.cy(r) + full.pitch / 2 + 4; y++)
                        for (int x = (int) (full.cx(c) - full.pitch / 2) - 4; x <= full.cx(c) + full.pitch / 2 + 4; x++)
                            if (x >= 0 && y >= 0 && x < cl.w && y < cl.h) px[y * cl.w + x] = fill;
                }
            Board plain = Vision.parseBoard(cl);
            System.out.println("почти пустое поле: обычный разбор -> " + (plain == null ? "null" : plain.rows + "x" + plain.cols) + ", экран " + Vision.classify(cl));
            Brain gb = new Brain(9);
            for (int i = 0; i < 3; i++) gb.next(lv);
            int noBoard = 0;
            for (int i = 0; i < 20; i++) {
                Brain.Action a = gb.next(cl);
                if (a.note.startsWith("no board") || a.note.equals("board not found")) noBoard++;
            }
            check(noBoard == 0, "почти пустое поле читается по запомненной решётке, бот не ищет поле (пропусков " + noBoard + ")");
        }
        // Экран похож на уровень, но поле не читается: бот не должен висеть вечно, а должен тапать.
        {
            Frame lv = load(dir + "/14132.jpg");
            int[] px = lv.px.clone();
            Frame nb = new Frame(px, lv.w, lv.h);
            for (int y = nb.y(120); y < nb.y(1000); y++)
                for (int x = nb.x(450); x < nb.x(2050); x++) px[y * nb.w + x] = 0xFF7A6A5A;
            Brain nbb = new Brain(5);
            int taps = 0;
            for (int i = 0; i < 25; i++) {
                Brain.Action a = nbb.next(nb);
                if (a.kind == Brain.Kind.TAP) taps++;
            }
            check(taps >= 5, "экран без читаемого поля: бот тапает, а не висит (тапов " + taps + ", экран " + Vision.classify(nb) + ")");
        }
        // Финал с запасом ходов: цифры счётчика бегут каждый кадр, самолётики летят. Бот должен тапать, а не искать ходы.
        {
            BufferedImage baseImg = ImageIO.read(new File(dir + "/14550.jpg"));
            Frame[] counting = new Frame[12];
            for (int k = 0; k < counting.length; k++) {
                BufferedImage bi = new BufferedImage(baseImg.getWidth(), baseImg.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = bi.createGraphics();
                g2.drawImage(baseImg, 0, 0, null);
                g2.setColor(new Color(190, 50, 50));
                g2.fillRect(140, 770, 230, 100);
                g2.setColor(Color.WHITE);
                g2.setFont(new Font("SansSerif", Font.BOLD, 90));
                g2.drawString(String.valueOf(252 - k * 7), 150, 850);
                g2.dispose();
                int[] px = new int[bi.getWidth() * bi.getHeight()];
                bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), px, 0, bi.getWidth());
                counting[k] = new Frame(px, bi.getWidth(), bi.getHeight());
            }
            Brain fb = new Brain(41);
            fb.forceMovesThisLevelForTest(5);
            for (int i = 0; i < 6; i++) fb.next(counting[0]); // обычная игра: число не меняется
            int taps = 0, moveActs = 0;
            for (int k = 1; k < counting.length; k++) {
                Brain.Action a = fb.next(counting[k]);
                if (k >= 4) {
                    if (a.note.contains("finish animation")) taps++;
                    if (a.note.startsWith("move")) moveActs++;
                }
            }
            check(taps >= 7 && moveActs == 0, "финал (цифры ходов бегут вниз): бот тапает в центр и не ходит; тапов " + taps + ", ходов " + moveActs);
            // Начало уровня: число ходов набегает/крутится, но ни одного хода ещё не сделано - это НЕ финал.
            Brain sb2 = new Brain(43);
            int falseTaps = 0;
            for (int k = 0; k < counting.length; k++) {
                if (sb2.next(counting[k]).note.contains("finish animation")) falseTaps++;
            }
            check(falseTaps == 0, "в начале уровня бегущее число не принимается за финал (ложных тапов " + falseTaps + ")");
            // Обычная игра: цифра меняется один раз после хода - это не финал.
            Brain nb = new Brain(42);
            for (int i = 0; i < 5; i++) nb.next(counting[0]);
            nb.next(counting[1]);
            int tp = 0;
            for (int i = 0; i < 6; i++) if (nb.next(counting[1]).note.contains("finish animation")) tp++;
            check(tp == 0, "одно изменение числа ходов - не финал");
        }
        // Любое неизвестное тёмное окно пропускается сразу (центр или зелёная кнопка), без ожидания.
        {
            BufferedImage bi = ImageIO.read(new File(dir + "/14550.jpg"));
            Graphics2D g2 = bi.createGraphics();
            g2.setColor(new Color(0, 0, 0, 215));
            g2.fillRect(0, 0, bi.getWidth(), bi.getHeight());
            g2.dispose();
            int[] px = new int[bi.getWidth() * bi.getHeight()];
            bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), px, 0, bi.getWidth());
            Frame dim = new Frame(px, bi.getWidth(), bi.getHeight());
            Vision.Screen sc = Vision.classify(dim);
            Brain pb = new Brain(51);
            int acted = 0;
            for (int i = 0; i < 3; i++) {
                Brain.Action a = pb.next(dim);
                if (a.kind == Brain.Kind.TAP) acted++;
            }
            check(sc == Vision.Screen.POPUP_OTHER && acted == 3, "неизвестное тёмное окно (" + sc + "): тап с первого кадра, " + acted + " из 3");
        }
        // Подарок от кота в начале уровня (дискошар и бомба, пара секунд анимации): ни золото, ни исчезнувшие цифры,
        // ни сцена не должны считаться концом уровня, пока не сделано 3 хода.
        {
            BufferedImage baseImg = ImageIO.read(new File(dir + "/14550.jpg"));
            BufferedImage gold = new BufferedImage(baseImg.getWidth(), baseImg.getHeight(), BufferedImage.TYPE_INT_ARGB);
            Graphics2D g2 = gold.createGraphics();
            g2.drawImage(baseImg, 0, 0, null);
            g2.setColor(new Color(255, 200, 40));
            g2.fillOval(130, 765, 130, 110);      // золотая звезда/монета в слоте ходов
            g2.dispose();
            int[] px = new int[gold.getWidth() * gold.getHeight()];
            gold.getRGB(0, 0, gold.getWidth(), gold.getHeight(), px, 0, gold.getWidth());
            Frame goldF = new Frame(px, gold.getWidth(), gold.getHeight());
            BufferedImage empty = new BufferedImage(baseImg.getWidth(), baseImg.getHeight(), BufferedImage.TYPE_INT_ARGB);
            g2 = empty.createGraphics();
            g2.drawImage(baseImg, 0, 0, null);
            g2.setColor(new Color(190, 50, 50));
            g2.fillRect(105, 755, 300, 160);
            g2.dispose();
            int[] px2 = new int[empty.getWidth() * empty.getHeight()];
            empty.getRGB(0, 0, empty.getWidth(), empty.getHeight(), px2, 0, empty.getWidth());
            Frame emptyF = new Frame(px2, empty.getWidth(), empty.getHeight());
            Brain gift = new Brain(61);
            int wrongTaps = 0;
            for (int i = 0; i < 10; i++) {
                Frame fr = (i % 2 == 0) ? goldF : emptyF;
                if (gift.next(fr).note.contains("finish")) wrongTaps++;
            }
            check(wrongTaps == 0, "подарок кота в начале уровня: золото/пустой слот не принимаются за конец (ложных тапов " + wrongTaps + ")");
        }
        // Цвет панелей зависит от комнаты: перекрашиваем красное в зелёное/синее/фиолетовое - всё равно уровень.
        {
            String[] lvNames = {"14132.jpg", "14509.jpg", "14550.jpg", "14713.jpg"};
            int[] shifts = {120, 200, 280};
            for (String n : lvNames) {
                BufferedImage src = ImageIO.read(new File(dir + "/" + n));
                for (int sh : shifts) {
                    BufferedImage bi = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
                    for (int y = 0; y < src.getHeight(); y++) {
                        for (int x = 0; x < src.getWidth(); x++) {
                            int c = src.getRGB(x, y);
                            float[] hsb = Color.RGBtoHSB((c >> 16) & 255, (c >> 8) & 255, c & 255, null);
                            float hue = hsb[0] * 360f;
                            if ((hue < 25 || hue > 335) && hsb[1] > 0.4f) {
                                hue = (hue + sh) % 360f;
                                c = Color.HSBtoRGB(hue / 360f, hsb[1], hsb[2]);
                            }
                            bi.setRGB(x, y, c);
                        }
                    }
                    int[] px = new int[bi.getWidth() * bi.getHeight()];
                    bi.getRGB(0, 0, bi.getWidth(), bi.getHeight(), px, 0, bi.getWidth());
                    Frame fr = new Frame(px, bi.getWidth(), bi.getHeight());
                    check(Vision.classify(fr) == Vision.Screen.LEVEL, n + ": панели другого цвета (сдвиг " + sh + "°) - всё равно уровень, а не окно: " + Vision.classify(fr));
                }
                // затемнённый уровень (окно поверх) - это окно, а не уровень
                BufferedImage dim = new BufferedImage(src.getWidth(), src.getHeight(), BufferedImage.TYPE_INT_ARGB);
                Graphics2D g2 = dim.createGraphics();
                g2.drawImage(src, 0, 0, null);
                g2.setColor(new Color(0, 0, 0, 160));
                g2.fillRect(0, 0, dim.getWidth(), dim.getHeight());
                g2.dispose();
                int[] px = new int[dim.getWidth() * dim.getHeight()];
                dim.getRGB(0, 0, dim.getWidth(), dim.getHeight(), px, 0, dim.getWidth());
                Vision.Screen ds = Vision.classify(new Frame(px, dim.getWidth(), dim.getHeight()));
                check(ds != Vision.Screen.LEVEL, n + ": затемнённый кадр не считается уровнем: " + ds);
            }
        }
        System.out.println(failures == 0 ? "ALL BRAIN CHECKS PASSED" : (failures + " FAILURES"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
