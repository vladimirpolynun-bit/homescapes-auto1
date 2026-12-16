package com.homebot.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Поиск лучшего хода: перебираем все обмены соседних клеток и оцениваем результат.
 * Учитывает цели уровня через {@link Knowledge}: коробки ломаются совпадениями рядом,
 * орехи - только бустерами, поэтому при орехах бот сильнее стремится строить и применять бустеры.
 */
public final class MoveFinder {
    private MoveFinder() {}

    public static final class Move {
        public final int r1, c1, r2, c2;
        public double score;

        public Move(int r1, int c1, int r2, int c2, double score) {
            this.r1 = r1;
            this.c1 = c1;
            this.r2 = r2;
            this.c2 = c2;
            this.score = score;
        }

        public String key() {
            return r1 + "," + c1 + ">" + r2 + "," + c2;
        }

        @Override
        public String toString() {
            return "(" + r1 + "," + c1 + ")<->(" + r2 + "," + c2 + ") score=" + score;
        }
    }

    /** Все обмены, дающие эффект, по убыванию оценки. */
    public static List<Move> rank(int[][] g, Random rnd) {
        return rank(g, rnd, null);
    }

    /**
     * То же, но клетки с locked[r][c] == true двигать нельзя (замороженные, в цепях, в паутине).
     * Такие фишки по-прежнему участвуют в совпадениях, просто не обмениваются.
     */
    public static List<Move> rank(int[][] g, Random rnd, boolean[][] locked) {
        List<Move> res = new ArrayList<>();
        int R = g.length, C = g[0].length;
        List<int[]> nuts = new ArrayList<>();
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                if (g[r][c] == Board.NUT) nuts.add(new int[]{r, c});
            }
        }
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                if (!Board.canSwap(g[r][c])) continue;
                if (locked != null && locked[r][c]) continue;
                if (c + 1 < C && Board.canSwap(g[r][c + 1]) && !(locked != null && locked[r][c + 1])) {
                    consider(g, r, c, r, c + 1, rnd, res, nuts);
                }
                if (r + 1 < R && Board.canSwap(g[r + 1][c]) && !(locked != null && locked[r + 1][c])) {
                    consider(g, r, c, r + 1, c, rnd, res, nuts);
                }
            }
        }
        Collections.sort(res, new Comparator<Move>() {
            @Override
            public int compare(Move a, Move b) {
                return Double.compare(b.score, a.score);
            }
        });
        return res;
    }

    /** Вес лучшего следующего хода при двухходовом поиске (0 - выключено). */
    public static volatile double followWeight = 0.6;
    public static volatile int deepTop = 8;

    /**
     * Двухходовый поиск, как в шахматах: для лучших кандидатов разыгрываем ход (убираем всё, что сошлось, фишки падают,
     * новые сверху неизвестны), и смотрим, какой лучший ход остаётся следом. Ход, после которого партия тупиковая
     * (нет следующих ходов), теряет очки, ход, открывающий хорошее продолжение, получает бонус.
     */
    public static List<Move> rankDeep(int[][] g, Random rnd, boolean[][] locked) {
        List<Move> res = rank(g, rnd, locked);
        if (followWeight <= 0 || res.size() < 2) return res;
        int n = Math.min(deepTop, res.size());
        for (int i = 0; i < n; i++) {
            Move m = res.get(i);
            m.score += followWeight * followUp(g, m, locked);
        }
        Collections.sort(res, new Comparator<Move>() {
            @Override
            public int compare(Move a, Move b) {
                return Double.compare(b.score, a.score);
            }
        });
        return res;
    }

    /** Лучшая оценка следующего хода после данного (с учётом каскадов от известных фишек). */
    public static double followUp(int[][] g, Move m, boolean[][] locked) {
        int R = g.length, C = g[0].length;
        int[][] h = new int[R][C];
        for (int r = 0; r < R; r++) h[r] = g[r].clone();
        int t = h[m.r1][m.c1];
        h[m.r1][m.c1] = h[m.r2][m.c2];
        h[m.r2][m.c2] = t;
        boolean cleared = false;
        for (int wave = 0; wave < 3; wave++) {
            boolean[][] mk = new boolean[R][C];
            boolean any = false;
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int v = h[r][c];
                    if (v < 0) continue;
                    int x = c;
                    while (x + 1 < C && h[r][x + 1] == v) x++;
                    if (x - c + 1 >= 3) { for (int k = c; k <= x; k++) mk[r][k] = true; any = true; }
                    int y = r;
                    while (y + 1 < R && h[y + 1][c] == v) y++;
                    if (y - r + 1 >= 3) { for (int k = r; k <= y; k++) mk[k][c] = true; any = true; }
                }
            }
            if (!any) break;
            cleared = true;
            for (int r = 0; r < R; r++) for (int c = 0; c < C; c++) if (mk[r][c]) h[r][c] = HOLE;
            gravity(h);
        }
        if (!cleared) return 0;
        List<Move> next = rank(h, null, null);
        if (next.isEmpty()) return -40; // тупик: после хода играть нечем (до прихода новых фишек)
        return next.get(0).score;
    }

    /** Вообще все возможные обмены (без оценки) - запасной вариант, когда осмысленных ходов нет. */
    public static List<Move> allSwaps(int[][] g) {
        return allSwaps(g, null);
    }

    public static List<Move> allSwaps(int[][] g, boolean[][] locked) {
        List<Move> res = new ArrayList<>();
        int R = g.length, C = g[0].length;
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                if (!Board.canSwap(g[r][c])) continue;
                if (locked != null && locked[r][c]) continue;
                if (c + 1 < C && Board.canSwap(g[r][c + 1]) && g[r][c] != g[r][c + 1]
                        && !(locked != null && locked[r][c + 1])) {
                    res.add(new Move(r, c, r, c + 1, 0));
                }
                if (r + 1 < R && Board.canSwap(g[r + 1][c]) && g[r][c] != g[r + 1][c]
                        && !(locked != null && locked[r + 1][c])) {
                    res.add(new Move(r, c, r + 1, c, 0));
                }
            }
        }
        return res;
    }

    private static void consider(int[][] g, int r1, int c1, int r2, int c2, Random rnd, List<Move> out,
                                 List<int[]> nuts) {
        int a = g[r1][c1], b = g[r2][c2];
        if (a >= 0 && a == b) return; // обмен одинаковых фишек ничего не меняет
        g[r1][c1] = b;
        g[r2][c2] = a;
        double s = score(g, r1, c1, r2, c2, a == Board.SPECIAL, b == Board.SPECIAL, nuts);
        g[r1][c1] = a;
        g[r2][c2] = b;
        if (s > 0) {
            s += 0.2 * (r1 + r2) / 2.0;       // небольшое предпочтение нижним рядам (больше каскадов)
            s += rnd == null ? 0 : rnd.nextDouble() * 0.5; // разрыв ничьих
            out.add(new Move(r1, c1, r2, c2, s));
        }
    }

    /** Оценка поля ПОСЛЕ обмена. Только совпадения, затрагивающие две обменянные клетки. */
    static double score(int[][] g, int r1, int c1, int r2, int c2, boolean special1, boolean special2,
                        List<int[]> nuts) {
        int R = g.length, C = g[0].length;
        boolean haveNuts = nuts != null && !nuts.isEmpty();
        double s = 0;
        if (special1 || special2) s += (special1 && special2) ? 300 : 120;

        // Бустер после обмена лежит в другой клетке: special1 был в (r1,c1) и переехал в (r2,c2).
        if (haveNuts) {
            if (special1) s += nutBonus(r2, c2, nuts);
            if (special2) s += nutBonus(r1, c1, nuts);
        }

        boolean[][] cleared = new boolean[R][C];
        double bonus = 0;
        int[][] cells = {{r1, c1}, {r2, c2}};
        for (int[] cell : cells) {
            int r = cell[0], c = cell[1];
            int t = g[r][c];
            if (t < 0) continue;
            // горизонталь
            int left = c, right = c;
            while (left - 1 >= 0 && g[r][left - 1] == t) left--;
            while (right + 1 < C && g[r][right + 1] == t) right++;
            int hl = right - left + 1;
            // вертикаль
            int up = r, down = r;
            while (up - 1 >= 0 && g[up - 1][c] == t) up--;
            while (down + 1 < R && g[down + 1][c] == t) down++;
            int vl = down - up + 1;
            if (hl >= 3) for (int x = left; x <= right; x++) cleared[r][x] = true;
            if (vl >= 3) for (int y = up; y <= down; y++) cleared[y][c] = true;
            double build = 0;
            if (hl >= 3 && vl >= 3) build += 80;            // угол/тройник -> бомба
            int len = Math.max(hl >= 3 ? hl : 0, vl >= 3 ? vl : 0);
            if (len == 4) build += 60;                      // 4 в ряд -> ракета
            if (len >= 5) build += 120;                     // 5 в ряд -> шар
            if (haveNuts) build *= Knowledge.POWERUP_BUILD_MULT_WITH_NUTS;
            bonus += build;
        }
        int count = 0;
        boolean[][] adj = new boolean[R][C];
        int adjCount = 0;
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                if (!cleared[r][c]) continue;
                count++;
                // Коробки и неопознанные препятствия ломаются совпадениями рядом. Орехи - нет, их тут не считаем.
                if (r > 0 && breakable(g[r - 1][c]) && !adj[r - 1][c]) { adj[r - 1][c] = true; adjCount++; }
                if (r + 1 < R && breakable(g[r + 1][c]) && !adj[r + 1][c]) { adj[r + 1][c] = true; adjCount++; }
                if (c > 0 && breakable(g[r][c - 1]) && !adj[r][c - 1]) { adj[r][c - 1] = true; adjCount++; }
                if (c + 1 < C && breakable(g[r][c + 1]) && !adj[r][c + 1]) { adj[r][c + 1] = true; adjCount++; }
            }
        }
        if (count == 0 && !(special1 || special2)) return 0;
        // Очищенные клетки + бонус за форму + бонус за соседние препятствия (цели уровня).
        return s + 10.0 * count + bonus + Knowledge.W_ADJ_OBSTACLE * adjCount + cascadeBonus(g, cleared);
    }

    private static final int HOLE = -9;
    /** Вес бонуса за каскад (для опытов; 0 отключает). */
    public static volatile double cascadeWeight = 25.0;

    /**
     * Что получится само после хода: убранные клетки освобождают место, фишки сверху падают, и если при этом сходятся
     * новые тройки, это бесплатный каскад. Новые фишки сверху неизвестны, поэтому считаем только то, что уже лежит на поле.
     * Препятствия и пустые клетки не двигаются и делят столбец на отрезки.
     */
    public static double cascadeBonus(int[][] g, boolean[][] cleared) {
        int R = g.length, C = g[0].length;
        int[][] h = new int[R][C];
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) h[r][c] = cleared[r][c] ? HOLE : g[r][c];
        }
        double total = 0, weight = 1.0;
        for (int wave = 0; wave < 3; wave++) {
            gravity(h);
            boolean[][] m = new boolean[R][C];
            int n = 0;
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int t = h[r][c];
                    if (t < 0) continue;
                    int x = c;
                    while (x + 1 < C && h[r][x + 1] == t) x++;
                    if (x - c + 1 >= 3) for (int k = c; k <= x; k++) if (!m[r][k]) { m[r][k] = true; n++; }
                    int y = r;
                    while (y + 1 < R && h[y + 1][c] == t) y++;
                    if (y - r + 1 >= 3) for (int k = r; k <= y; k++) if (!m[k][c]) { m[k][c] = true; n++; }
                }
            }
            if (n == 0) break;
            total += weight * cascadeWeight * n;
            weight *= 0.7;
            for (int r = 0; r < R; r++) for (int c = 0; c < C; c++) if (m[r][c]) h[r][c] = HOLE;
        }
        return total;
    }

    private static boolean movable(int t) {
        return t >= 0 || t == Board.SPECIAL || t == Board.NUT;
    }

    private static void gravity(int[][] h) {
        int R = h.length, C = h[0].length;
        for (int c = 0; c < C; c++) {
            int r = R - 1;
            while (r >= 0) {
                if (!movable(h[r][c]) && h[r][c] != HOLE) { r--; continue; }
                // отрезок столбца без неподвижных клеток: от r вверх
                int top = r;
                while (top - 1 >= 0 && (movable(h[top - 1][c]) || h[top - 1][c] == HOLE)) top--;
                int w = r;
                for (int k = r; k >= top; k--) {
                    if (movable(h[k][c])) {
                        int v = h[k][c];
                        h[k][c] = HOLE;
                        h[w][c] = v;
                        w--;
                    }
                }
                r = top - 1;
            }
        }
    }

    /** Препятствие, которое ломается совпадением рядом. */
    private static boolean breakable(int t) {
        return t == Board.CRATE || t == Board.BLOCK;
    }

    /** Бонус за бустер в клетке (r,c): ракета бьёт по строке/столбцу, бомба - в радиусе 2. */
    private static double nutBonus(int r, int c, List<int[]> nuts) {
        double b = 0;
        for (int[] n : nuts) {
            int dr = Math.abs(n[0] - r), dc = Math.abs(n[1] - c);
            if (dr == 0 || dc == 0 || (dr <= 2 && dc <= 2)) b += Knowledge.W_NUT_POWERUP;
        }
        return b;
    }
}
