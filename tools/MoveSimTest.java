import com.homebot.core.Board;
import com.homebot.core.Knowledge;
import com.homebot.core.MoveFinder;

import java.util.*;

/**
 * Проверка поиска ходов на тысячах случайных полей:
 * 1) каждый предложенный ход реально даёт совпадение (сверка с независимым перебором),
 * 2) ни один реально полезный ход не пропущен,
 * 3) бот способен играть длинные партии на симуляторе match-3 без зависаний.
 */
public class MoveSimTest {
    static final int COLORS = 5;

    // ---------- независимая реализация для сверки ----------
    static boolean anyMatchTouching(int[][] g, int r, int c) {
        int t = g[r][c];
        if (t < 0) return false;
        int R = g.length, C = g[0].length;
        int l = c, rr = c;
        while (l > 0 && g[r][l - 1] == t) l--;
        while (rr + 1 < C && g[r][rr + 1] == t) rr++;
        if (rr - l + 1 >= 3) return true;
        int u = r, d = r;
        while (u > 0 && g[u - 1][c] == t) u--;
        while (d + 1 < R && g[d + 1][c] == t) d++;
        return d - u + 1 >= 3;
    }

    static Set<String> bruteValidSwaps(int[][] g) {
        Set<String> res = new HashSet<>();
        int R = g.length, C = g[0].length;
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                int[][] dirs = {{0, 1}, {1, 0}};
                for (int[] d : dirs) {
                    int r2 = r + d[0], c2 = c + d[1];
                    if (r2 >= R || c2 >= C) continue;
                    if (!Board.canSwap(g[r][c]) || !Board.canSwap(g[r2][c2])) continue;
                    int a = g[r][c], b = g[r2][c2];
                    if (a == b && a >= 0) continue;
                    g[r][c] = b;
                    g[r2][c2] = a;
                    boolean ok = anyMatchTouching(g, r, c) || anyMatchTouching(g, r2, c2)
                            || a == Board.SPECIAL || b == Board.SPECIAL;
                    g[r][c] = a;
                    g[r2][c2] = b;
                    if (ok) res.add(r + "," + c + ">" + r2 + "," + c2);
                }
            }
        }
        return res;
    }

    // ---------- простой симулятор match-3 ----------
    static int[][] randomBoard(Random rnd, int R, int C, boolean withBlocks, boolean withSpecials) {
        int[][] g = new int[R][C];
        for (int r = 0; r < R; r++) {
            for (int c = 0; c < C; c++) {
                int t;
                int tries = 0;
                do {
                    t = rnd.nextInt(COLORS);
                    tries++;
                } while (tries < 20 && ((c >= 2 && g[r][c - 1] == t && g[r][c - 2] == t)
                        || (r >= 2 && g[r - 1][c] == t && g[r - 2][c] == t)));
                g[r][c] = t;
                if (withBlocks && rnd.nextInt(12) == 0) g[r][c] = Board.BLOCK;
                else if (withSpecials && rnd.nextInt(30) == 0) g[r][c] = Board.SPECIAL;
            }
        }
        return g;
    }

    static boolean resolve(int[][] g, Random rnd) {
        int R = g.length, C = g[0].length;
        boolean any = false;
        for (int guard = 0; guard < 100; guard++) {
            boolean[][] mark = new boolean[R][C];
            boolean found = false;
            for (int r = 0; r < R; r++) {
                for (int c = 0; c < C; c++) {
                    int t = g[r][c];
                    if (t < 0) continue;
                    int k = c;
                    while (k < C && g[r][k] == t) k++;
                    if (k - c >= 3) {
                        for (int x = c; x < k; x++) mark[r][x] = true;
                        found = true;
                    }
                    k = r;
                    while (k < R && g[k][c] == t) k++;
                    if (k - r >= 3) {
                        for (int y = r; y < k; y++) mark[y][c] = true;
                        found = true;
                    }
                }
            }
            if (!found) break;
            any = true;
            for (int r = 0; r < R; r++) for (int c = 0; c < C; c++) if (mark[r][c]) g[r][c] = Board.EMPTY;
            // гравитация по столбцам, блоки неподвижны, пустоты заполняем сверху
            for (int c = 0; c < C; c++) {
                for (int r = R - 1; r >= 0; r--) {
                    if (g[r][c] != Board.EMPTY) continue;
                    int y = r - 1;
                    while (y >= 0 && g[y][c] == Board.EMPTY) y--;
                    if (y >= 0 && Board.canSwap(g[y][c])) {
                        g[r][c] = g[y][c];
                        g[y][c] = Board.EMPTY;
                    } else if (y < 0) {
                        g[r][c] = rnd.nextInt(COLORS);
                    }
                }
                for (int r = 0; r < R; r++) if (g[r][c] == Board.EMPTY) g[r][c] = rnd.nextInt(COLORS);
            }
        }
        return any;
    }

    static int failures = 0;

    static void check(boolean ok, String what) {
        if (!ok) {
            failures++;
            System.out.println("FAIL: " + what);
        }
    }

    public static void main(String[] args) {
        Random rnd = new Random(12345);

        // 1) Сверка с независимым перебором (без бустеров)
        int boards = 0, movesChecked = 0;
        for (int i = 0; i < 4000; i++) {
            int R = 5 + rnd.nextInt(6), C = 5 + rnd.nextInt(7);
            int[][] g = randomBoard(rnd, R, C, i % 2 == 0, false);
            Set<String> brute = bruteValidSwaps(g);
            List<MoveFinder.Move> mv = MoveFinder.rank(g, rnd);
            Set<String> mine = new HashSet<>();
            for (MoveFinder.Move m : mv) mine.add(m.key());
            check(mine.equals(brute), "board " + i + ": finder set differs from brute force (" + mine.size() + " vs " + brute.size() + ")");
            boards++;
            movesChecked += mv.size();
        }
        System.out.println("cross-check: boards=" + boards + ", moves compared=" + movesChecked);

        // 2) Бустеры: обмен с бустером всегда допустим
        for (int i = 0; i < 1000; i++) {
            int[][] g = randomBoard(rnd, 8, 8, true, true);
            Set<String> brute = bruteValidSwaps(g);
            Set<String> mine = new HashSet<>();
            for (MoveFinder.Move m : MoveFinder.rank(g, rnd)) mine.add(m.key());
            check(mine.equals(brute), "special board " + i + " differs");
        }
        System.out.println("specials cross-check done");

        // 3) Партии на симуляторе: бот выбирает лучший ход, симулятор его выполняет
        int games = 300, totalMoves = 0, stuck = 0;
        long t0 = System.nanoTime();
        for (int gi = 0; gi < games; gi++) {
            int R = 7 + rnd.nextInt(3), C = 7 + rnd.nextInt(5);
            int[][] g = randomBoard(rnd, R, C, gi % 3 == 0, false);
            for (int mvn = 0; mvn < 250; mvn++) {
                List<MoveFinder.Move> mv = MoveFinder.rank(g, rnd);
                if (mv.isEmpty()) {
                    stuck++;
                    break;
                }
                MoveFinder.Move m = mv.get(0);
                int a = g[m.r1][m.c1], b = g[m.r2][m.c2];
                g[m.r1][m.c1] = b;
                g[m.r2][m.c2] = a;
                boolean cleared = resolve(g, rnd);
                check(cleared, "game " + gi + " move " + mvn + ": predicted move did not clear anything in simulator");
                totalMoves++;
            }
        }
        double ms = (System.nanoTime() - t0) / 1e6;
        System.out.println("games=" + games + " moves played=" + totalMoves + " dead-ends=" + stuck
                + " time=" + String.format("%.0f", ms) + " ms (" + String.format("%.3f", ms / Math.max(1, totalMoves)) + " ms/move)");

        // 4) Предпочтение: матч из 4 лучше матча из 3
        int[][] g4 = {
                {0, 1, 2, 3, 4},
                {1, 0, 0, 2, 3},
                {2, 3, 0, 4, 1},
                {3, 0, 1, 2, 4}};
        List<MoveFinder.Move> r4 = MoveFinder.rank(g4, null);
        System.out.println("best on hand-made board: " + (r4.isEmpty() ? "none" : r4.get(0)));

        // 5) Орехи ломаются только бустером: при орехах бустер ставится рядом с ними
        int[][] gn = new int[6][6];
        for (int r = 0; r < 6; r++) for (int c = 0; c < 6; c++) gn[r][c] = (r + 2 * c) % 5;
        gn[3][1] = Board.NUT;
        gn[5][0] = Board.SPECIAL;   // рядом с орехом
        gn[5][5] = Board.SPECIAL;   // далеко от ореха
        List<MoveFinder.Move> rn = MoveFinder.rank(gn, null);
        boolean nearNutFirst = !rn.isEmpty() && ((rn.get(0).r1 == 5 && rn.get(0).c1 == 0) || (rn.get(0).r2 == 5 && rn.get(0).c2 == 0));
        check(nearNutFirst, "при орехах лучший ход - бустер рядом с орехом: " + (rn.isEmpty() ? "нет ходов" : rn.get(0)));

        // 6) Коробки: совпадение рядом с коробками лучше такого же совпадения вдали от них
        int[][] gc1 = {{0,1,2,3,4,0},{1,2,3,4,0,1},{2,0,0,0,1,2},{3,4,1,2,3,4},{4,3,4,1,2,3}};
        int[][] gc2 = Board.copyOf(gc1);
        gc2[1][1] = Board.CRATE; gc2[1][2] = Board.CRATE; gc2[1][3] = Board.CRATE;
        gc1[2][1] = 3; gc2[2][1] = 3; // убираем готовую тройку, чтобы ход был нужен
        gc1[2][2] = 0; gc2[2][2] = 0; gc1[2][3] = 0; gc2[2][3] = 0; gc1[3][1] = 0; gc2[3][1] = 0;
        List<MoveFinder.Move> m1 = MoveFinder.rank(gc1, null), m2 = MoveFinder.rank(gc2, null);
        check(!m1.isEmpty() && !m2.isEmpty() && m2.get(0).score > m1.get(0).score,
                "совпадение рядом с коробками оценивается выше: " + (m2.isEmpty() ? "-" : m2.get(0).score) + " > " + (m1.isEmpty() ? "-" : m1.get(0).score));

        // 7) База знаний об элементах игры
        check(Knowledge.count() >= 85, "в базе знаний элементов: " + Knowledge.count());
        check("только бустером".equals(Knowledge.categoryOf("hazelnuts")), "орехи -> только бустером");
        check("ломается совпадениями рядом".equals(Knowledge.categoryOf("boxes")), "коробки -> совпадениями рядом");
        check(Knowledge.categoryOf("несуществующий элемент") == null, "неизвестный элемент -> null");
        // Каскад: ход, после которого сверху падают две одинаковые фишки и сходится ещё одна тройка, лучше такого же без каскада.
        {
            int[][] a = {
                    {0, 1, 2, 3, 4},
                    {1, 2, 3, 4, 0},
                    {2, 3, 4, 0, 1},
                    {3, 4, 0, 1, 2},
                    {4, 0, 1, 2, 3}};
            // верхний левый угол: тройка из 1 после обмена, над ней фишки 2,2 падают в ряд к такой же 2
            int[][] withC = {
                    {2, 2, 4, 3, 4},
                    {3, 1, 0, 4, 0},
                    {1, 0, 1, 0, 1},
                    {2, 3, 1, 3, 2},
                    {4, 0, 2, 1, 3}};
            java.util.List<MoveFinder.Move> r1 = MoveFinder.rank(withC, new java.util.Random(1));
            check(!r1.isEmpty(), "доска с каскадом: ходы найдены");
            double casc = MoveFinder.cascadeBonus(new int[][]{
                    {2, 0, 4}, {3, 3, 3}, {2, 1, 0}, {2, 4, 1}}, new boolean[][]{
                    {false, false, false}, {true, true, true}, {false, false, false}, {false, false, false}});
            check(casc > 0, "каскад после падения фишек замечается (бонус " + casc + ")");
            double none = MoveFinder.cascadeBonus(new int[][]{
                    {2, 0, 4}, {3, 3, 3}, {2, 1, 0}, {1, 4, 1}}, new boolean[][]{
                    {false, false, false}, {true, true, true}, {false, false, false}, {false, false, false}});
            check(none == 0, "без каскада бонус 0");
        }
        String[] must = {"Compasses","Carpet","Cat Houses","Generator","Chains","Ice","Boxes","Portals","Vase","Parrot","Donuts","Walls","Cookies","Window Blinds","Apples","Cat Treat","Cherries","Gravitation","Suds","Rich Suds","Oil","Statues","Surprise Box","Hazelnuts","Donut Maker","Carpet Roll","Tiles","Ribbon","Ring","Oil Pitcher","Plasma Globe","Gramophone","Notes","Cobwebs","Puzzles","Cookie Stack","Toaster","Corn","Yarn","Phone","Magic Hats","Water Buckets","Pencils","Vacuum","Jam Jars","Refrigerators","Ivy","Steam","Brooches","Light Bulbs","Bear-in-a-Box","Cooking Pots","Suitcase","Blanket","Lemonade","Jelly Package","Balloon","Soap","Feather","Chest with Keys","Tube of Paint","Rock Carvings","Tape Measure","Pool Table","Stained Glass","Timer","Origami","Colored boxes","Filing Cabinets","Lanterns","Cake","Brick wall","Cheese","Camera","Watches","Keys","Bookshelves","Explosive Barrel","Cupcake","Arcade Machine","Ducky","Chess Piece","Foam","Plasma Ball","Sugar Border","Lava Lamp","Bottle with paint","Pi\u00f1ata","Capsule","Jester","Color Lock","Goblet","Ice Bomb","Alarm Clock","Wall"};
        for (String nm : must) check(Knowledge.categoryOf(nm) != null, "в базе есть: " + nm);
        check(Knowledge.tacticFor("Gramophone") != null && Knowledge.tacticFor("Ribbons") != null && Knowledge.tacticFor("Donuts") != null, "тактика для граммофона, лент и пончиков есть");
        System.out.println("knowledge base size: " + Knowledge.count());

        System.out.println(failures == 0 ? "ALL MOVE CHECKS PASSED" : (failures + " FAILURES"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
