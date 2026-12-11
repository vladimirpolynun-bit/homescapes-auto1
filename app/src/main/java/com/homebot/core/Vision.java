package com.homebot.core;

/**
 * Распознавание экрана по пикселям: какой сейчас экран игры и что лежит на поле.
 * Опорные координаты заданы для 2400x1080 (Samsung S21 Ultra, FHD+, альбомная ориентация)
 * и автоматически масштабируются.
 */
public final class Vision {
    private Vision() {}

    public enum Screen { LEVEL, MAP, POPUP_LEVEL, POPUP_PUZZLE, POPUP_OTHER, UNKNOWN }

    // Цвет клетки поля (светло-сиреневый) и допуск. Линии сетки (166,186,223) попадают в тот же допуск.
    private static final int TILE_R = 154, TILE_G = 175, TILE_B = 222, TILE_TOL = 15;

    // Классы цвета фишек по оттенку.
    public static final int C_RED = 0, C_ORANGE = 1, C_YELLOW = 2, C_GREEN = 3,
            C_TEAL = 4, C_BLUE = 5, C_PURPLE = 6, C_PINK = 7;

    private interface Pred { boolean test(int c); }

    private static boolean tileish(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return Math.abs(r - TILE_R) <= TILE_TOL && Math.abs(g - TILE_G) <= TILE_TOL
                && Math.abs(b - TILE_B) <= TILE_TOL;
    }

    /** Фон поля-ковра (тёмная трава): тёмно-зелёный, заметно темнее ярких зелёных чашек. */
    private static boolean grassish(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return r <= 45 && b <= 60 && g >= 85 && g <= 160 && g - r >= 60;
    }

    /** Фон клетки: обычная плитка или трава ковра. */
    private static boolean bgish(int c) {
        return tileish(c) || grassish(c);
    }

    /**
     * Полноэкранная сцена после уровня (Остин в разных нарядах: обычный, сложный, очень сложный уровень):
     * нет ни панелей поля уровня, ни кнопок карты, ни тёмной подложки окна. Наряд не важен, смотрим на отсутствие интерфейса.
     */
    public static boolean fullScene(Frame f) {
        double redR = frac(f, 2070, 60, 2290, 1000, 4, Vision::panelRed);
        double gear = frac(f, 185, 945, 305, 1045, 2, Vision::panelRed);
        double dimL = frac(f, 0, 120, 150, 900, 3, Vision::dark);
        double mapG = frac(f, 2180, 20, 2330, 110, 2, Vision::vividGreen);
        if (!(redR < 0.10 && gear < 0.10 && mapG < 0.04 && dimL < 0.5)) return false;
        // Вспышка бустера или чёрный экран загрузки почти однотонны; сцена с Остином - богатая картинка.
        double sum = 0, sum2 = 0;
        int n = 0;
        for (int yy = 1; yy < 20; yy++) {
            for (int xx = 1; xx < 40; xx++) {
                int c = f.px[(f.h * yy / 20) * f.w + (f.w * xx / 40)];
                double lum = 0.3 * ((c >> 16) & 255) + 0.59 * ((c >> 8) & 255) + 0.11 * (c & 255);
                sum += lum;
                sum2 += lum * lum;
                n++;
            }
        }
        double mean = sum / n;
        return Math.sqrt(Math.max(0, sum2 / n - mean * mean)) >= 28;
    }

    /** Золото монеты (жёлто-оранжевое), не яркая лампа и не красная панель. */
    private static boolean coinGold(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return r >= 200 && g >= 120 && b <= 110 && r - b >= 130;
    }

    /**
     * Уровень пройден: на месте счётчика ходов (слева внизу) вместо цифры появляются монеты.
     * Пока идёт игра, там белые цифры на красной панели, золота нет.
     */
    public static boolean coinsInMoves(Frame f) {
        return frac(f, 110, 760, 400, 905, 2, Vision::coinGold) >= 0.04;
    }

    /**
     * Счётчик ходов пропал: в слоте слева внизу на уровне всегда крупные белые цифры (около 15% белых пикселей).
     * Когда уровень пройден, цифры заменяются монетами/иконкой и белого почти нет.
     */
    public static boolean countGone(Frame f) {
        return frac(f, 110, 760, 400, 905, 2, c -> ((c >> 16) & 255) > 225 && ((c >> 8) & 255) > 225 && (c & 255) > 225) < 0.03;
    }

    /** Отпечаток слота счётчика ходов (грубая выборка пикселей) - чтобы заметить, что цифры меняются. */
    public static int[] movesSlotPrint(Frame f) {
        int x0 = f.x(110), x1 = f.x(400), y0 = f.y(760), y1 = f.y(905);
        int step = Math.max(2, f.x(6));
        int nx = (x1 - x0) / step, ny = (y1 - y0) / step;
        int[] out = new int[nx * ny];
        int k = 0;
        for (int j = 0; j < ny; j++) {
            for (int i = 0; i < nx; i++) {
                out[k++] = f.px[(y0 + j * step) * f.w + x0 + i * step];
            }
        }
        return out;
    }

    /** Доля отличающихся точек между двумя отпечатками слота ходов. */
    public static double movesSlotChange(int[] a, int[] b) {
        if (a == null || b == null || a.length != b.length || a.length == 0) return 0;
        int d = 0;
        for (int i = 0; i < a.length; i++) {
            int dr = Math.abs(((a[i] >> 16) & 255) - ((b[i] >> 16) & 255));
            int dg = Math.abs(((a[i] >> 8) & 255) - ((b[i] >> 8) & 255));
            int db = Math.abs((a[i] & 255) - (b[i] & 255));
            if (dr + dg + db > 90) d++;
        }
        return d / (double) a.length;
    }

    private static boolean vividGreen(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return g >= 170 && r <= 110 && b <= 90 && g - r >= 90;
    }

    private static boolean skipBlue(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return b >= 220 && r <= 90 && g >= 110 && g <= 200;
    }

    private static boolean panelRed(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return r >= 140 && g <= 100 && b <= 95 && r - g >= 80;
    }

    private static boolean dark(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return (r + g + b) < 210; // средняя яркость < 70
    }

    /** Доля пикселей в прямоугольнике (опорные координаты), удовлетворяющих условию. */
    private static double frac(Frame f, int rx1, int ry1, int rx2, int ry2, int refStep, Pred p) {
        int x1 = clamp(f.x(rx1), 0, f.w - 1);
        int x2 = clamp(f.x(rx2), 0, f.w);
        int y1 = clamp(f.y(ry1), 0, f.h - 1);
        int y2 = clamp(f.y(ry2), 0, f.h);
        int step = Math.max(1, (int) Math.round(refStep * f.w / Frame.REF_W));
        int total = 0, hit = 0;
        for (int y = y1; y < y2; y += step) {
            int base = y * f.w;
            for (int x = x1; x < x2; x += step) {
                total++;
                if (p.test(f.px[base + x])) hit++;
            }
        }
        return total == 0 ? 0 : (double) hit / total;
    }

    private static int clamp(int v, int lo, int hi) {
        return v < lo ? lo : (v > hi ? hi : v);
    }

    /** Определяет, какой сейчас экран. */
    /**
     * Цвет панелей интерфейса уровня зависит от комнаты (красный, винный, малиновый и т.д.). Поэтому уровень узнаём ещё и
     * по структуре: боковые панели слева и справа - ярко окрашенные и одного оттенка. На карте и в окнах так не бывает,
     * а затемнённая подложка окна делает цвета тусклыми.
     */
    static boolean panelsLookLikeLevel(Frame f) {
        double[] l = stripHue(f, 112, 126, 420, 880);
        double[] r = stripHue(f, 2070, 2086, 200, 900);
        if (l[0] < 0.80 || r[0] < 0.80) return false;
        double d = Math.abs(l[1] - r[1]);
        d = Math.min(d, 360 - d);
        return d <= 15;
    }

    /** {доля ярких насыщенных точек, медианный оттенок в градусах} для вертикальной полосы (опорные координаты 2400x1080). */
    private static double[] stripHue(Frame f, int rx0, int rx1, int ry0, int ry1) {
        int x0 = f.x(rx0), x1 = Math.max(x0 + 1, f.x(rx1)), y0 = f.y(ry0), y1 = f.y(ry1);
        java.util.ArrayList<Double> hs = new java.util.ArrayList<>();
        int tot = 0;
        for (int y = y0; y < y1; y += 3) {
            for (int x = x0; x < x1; x += 2) {
                int c = f.px[y * f.w + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int mx = Math.max(r, Math.max(g, b)), mn = Math.min(r, Math.min(g, b));
                tot++;
                if (mx == 0) continue;
                double sat = (mx - mn) / (double) mx, val = mx / 255.0;
                if (sat < 0.45 || val < 0.5) continue;
                double h;
                double dd = mx - mn;
                if (mx == r) h = 60 * (((g - b) / dd) % 6);
                else if (mx == g) h = 60 * ((b - r) / dd + 2);
                else h = 60 * ((r - g) / dd + 4);
                if (h < 0) h += 360;
                hs.add(h);
            }
        }
        if (tot == 0 || hs.isEmpty()) return new double[]{0, -1};
        java.util.Collections.sort(hs);
        return new double[]{hs.size() / (double) tot, hs.get(hs.size() / 2)};
    }

    public static Screen classify(Frame f) {
        // Панели уровня яркие и одного оттенка; у затемнённого окна цвета тусклые, так что проверка безопасна.
        // Быстрая проверка по красным панелям (самый частый случай).
        double redR0 = frac(f, 2070, 60, 2290, 1000, 4, Vision::panelRed);
        double gear0 = frac(f, 185, 945, 305, 1045, 2, Vision::panelRed);
        double redLw0 = frac(f, 90, 330, 400, 900, 4, Vision::panelRed);
        if (redR0 >= 0.25 && (gear0 >= 0.20 || redLw0 >= 0.15)) return Screen.LEVEL;
        // Панели другого цвета: нужны яркие панели одного оттенка слева и справа плюс решётка поля (иначе яркий газон по
        // краям карты сошёл бы за панели).
        if (panelsLookLikeLevel(f) && parseBoard(f) != null) return Screen.LEVEL;
        double dimL = frac(f, 0, 120, 150, 900, 3, Vision::dark);
        // левый верх занимает наше плавающее окошко, поэтому берём полосу правее него
        double dimTop = frac(f, 700, 0, 2400, 40, 4, Vision::dark);
        if (dimL >= 0.85 && dimTop >= 0.85) {
            // Затемнённый фон => открыто окно (попап).
            if (frac(f, 880, 900, 1160, 990, 3, Vision::skipBlue) >= 0.30) return Screen.POPUP_PUZZLE;
            if (frac(f, 1000, 890, 1400, 990, 3, Vision::vividGreen) >= 0.25) return Screen.POPUP_LEVEL;
            return Screen.POPUP_OTHER;
        }
        // Уровень узнаём по постоянным элементам интерфейса: красная панель бустеров справа и красная кнопка
        // настроек слева внизу. Панель целей слева и размер поля у разных уровней разные, на них не опираемся.
        double redR = frac(f, 2070, 60, 2290, 1000, 4, Vision::panelRed);
        double gear = frac(f, 185, 945, 305, 1045, 2, Vision::panelRed);
        double redLw = frac(f, 90, 330, 400, 900, 4, Vision::panelRed);
        if (redR >= 0.25 && (gear >= 0.20 || redLw >= 0.15)) return Screen.LEVEL;
        if (frac(f, 2180, 20, 2330, 110, 2, Vision::vividGreen) >= 0.12) return Screen.MAP;
        // Последняя проверка: если на экране явно виден лист поля (решётка), это уровень, а не "неизвестное окно".
        if (parseBoard(f) != null) return Screen.LEVEL;
        return Screen.UNKNOWN;
    }

    /** Короткая строка с метриками экрана для статуса (чтобы по скриншоту понять, почему экран не узнан). */
    public static String metrics(Frame f) {
        double redR = frac(f, 2070, 60, 2290, 1000, 4, Vision::panelRed);
        double gear = frac(f, 185, 945, 305, 1045, 2, Vision::panelRed);
        double dimL = frac(f, 0, 120, 150, 900, 3, Vision::dark);
        double mapG = frac(f, 2180, 20, 2330, 110, 2, Vision::vividGreen);
        double coin = frac(f, 110, 760, 400, 905, 2, Vision::coinGold);
        return String.format(java.util.Locale.ROOT, "R%.2f G%.2f D%.2f M%.2f C%.2f", redR, gear, dimL, mapG, coin);
    }

    // ------------------------------------------------------------------------------------------
    // Разбор поля
    // ------------------------------------------------------------------------------------------

    /** Разбирает поле на экране уровня. Возвращает null, если поле найти не удалось. */
    public static Board parseBoard(Frame f) {
        final int W = f.w, H = f.h;
        final int xa = (int) (W * 0.17), xb = (int) (W * 0.855);

        // Светлые линии между клетками образуют регулярную решётку. Находим её шаг и сдвиг
        // по проекциям линий - так не мешают ящики, орехи и дыры в форме поля.
        int[] colL = new int[W];
        int[] rowL = new int[H];
        for (int y = 0; y < H; y++) {
            int base = y * W;
            for (int x = xa; x < xb; x++) {
                if (lineish(f.px[base + x])) {
                    colL[x]++;
                    rowL[y]++;
                }
            }
        }
        double[] cs = smooth(colL, 2);
        double[] rs = smooth(rowL, 2);
        double pitch0 = H / 10.0;

        double[] cb = combSearch(cs, xa, xb, pitch0 * 0.60, pitch0 * 1.15, 0.25);
        if (cb == null) return null;
        double pitch = cb[0];
        double phaseX = cb[1];
        // Строки: шаг тот же (клетки квадратные), уточняем в пределах +-1.5%.
        double[] rb = combSearch(rs, 0, H, pitch * 0.985, pitch * 1.015, 0.1);
        if (rb == null) return null;
        double pitchY = rb[0];
        double phaseY = rb[1];
        pitch = (pitch + pitchY) / 2.0;

        // Решётка клеток: границы в phase + k*pitch, берём клетки целиком внутри области поиска.
        int kx0 = (int) Math.ceil((xa - 6 - phaseX) / pitch);
        int kx1 = (int) Math.floor((xb + 6 - phaseX) / pitch) - 1;
        int ky0 = (int) Math.ceil((-6 - phaseY) / pitch);
        int ky1 = (int) Math.floor((H + 6 - phaseY) / pitch) - 1;
        int cols = kx1 - kx0 + 1, rows = ky1 - ky0 + 1;
        if (cols < 2 || rows < 2 || cols > 24 || rows > 24) return null;

        int[][] g = new int[rows][cols];
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                double cx = phaseX + (kx0 + c + 0.5) * pitch;
                double cy = phaseY + (ky0 + r + 0.5) * pitch;
                g[r][c] = classifyCell(f, cx, cy, pitch);
            }
        }

        // Обрезаем края, где одни непроходимые клетки (фон за пределами поля).
        int top = 0, bottom = rows - 1, left = 0, right = cols - 1;
        while (top <= bottom && rowAllBlock(g, top, left, right)) top++;
        while (bottom >= top && rowAllBlock(g, bottom, left, right)) bottom--;
        while (left <= right && colAllBlock(g, left, top, bottom)) left++;
        while (right >= left && colAllBlock(g, right, top, bottom)) right--;
        if (top > bottom || left > right) return null;
        int nr = bottom - top + 1, nc = right - left + 1;
        if (nr < 2 || nc < 2) return null;
        int[][] out = new int[nr][nc];
        int live = 0;
        for (int r = 0; r < nr; r++) {
            for (int c = 0; c < nc; c++) {
                out[r][c] = g[top + r][left + c];
                if (out[r][c] != Board.BLOCK) live++;
            }
        }
        if (live < 4) return null;
        double x0 = phaseX + (kx0 + left) * pitch;
        double y0 = phaseY + (ky0 + top) * pitch;
        return new Board(nr, nc, x0, y0, pitch, out);
    }

    /**
     * Читает поле по уже известной решётке (из прошлых кадров этого уровня). Нужна, когда на поле осталось мало клеток и
     * по линиям решётку не найти: обычный разбор тогда возвращает null или крошечный кусок поля.
     */
    public static Board parseWith(Frame f, Board h) {
        if (h == null || f.w <= 0) return null;
        int[][] g = new int[h.rows][h.cols];
        int live = 0;
        for (int r = 0; r < h.rows; r++) {
            for (int c = 0; c < h.cols; c++) {
                g[r][c] = classifyCell(f, h.cx(c), h.cy(r), h.pitch);
                if (g[r][c] != Board.BLOCK) live++;
            }
        }
        if (live < 1) return null;
        return new Board(h.rows, h.cols, h.x0, h.y0, h.pitch, g);
    }

    private static boolean rowAllBlock(int[][] g, int r, int c0, int c1) {
        for (int c = c0; c <= c1; c++) if (g[r][c] != Board.BLOCK) return false;
        return true;
    }

    private static boolean colAllBlock(int[][] g, int c, int r0, int r1) {
        for (int r = r0; r <= r1; r++) if (g[r][c] != Board.BLOCK) return false;
        return true;
    }

    private static boolean lineish(int c) {
        int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
        return Math.abs(r - 166) <= 6 && Math.abs(g - 186) <= 6 && Math.abs(b - 223) <= 6;
    }

    private static double[] smooth(int[] a, int rad) {
        double[] out = new double[a.length];
        for (int i = 0; i < a.length; i++) {
            double s = 0;
            int n = 0;
            for (int d = -rad; d <= rad; d++) {
                int j = i + d;
                if (j >= 0 && j < a.length) {
                    s += a[j];
                    n++;
                }
            }
            out[i] = s / n;
        }
        return out;
    }

    /**
     * Ищет "гребёнку" с шагом p в [pMin, pMax] и сдвигом phase, у которой зубья попадают на максимум проекции.
     * Возвращает {pitch, phase} или null, если линий почти нет.
     */
    private static double[] combSearch(double[] proj, int from, int to, double pMin, double pMax, double pStep) {
        double bestScore = -1, bestP = 0, bestPh = 0;
        double total = 0;
        for (int i = from; i < to; i++) total += proj[i];
        if (total < 50) return null;
        for (double p = pMin; p <= pMax + 1e-9; p += pStep) {
            for (double ph = 0; ph < p; ph += 0.5) {
                double sum = 0;
                int teeth = 0;
                for (double x = ph; x < to; x += p) {
                    int xi = (int) Math.round(x);
                    if (xi < from) continue;
                    if (xi >= to) break;
                    sum += proj[xi];
                    teeth++;
                }
                if (teeth < 3) continue;
                if (sum > bestScore) {
                    bestScore = sum;
                    bestP = p;
                    bestPh = ph;
                }
            }
        }
        if (bestScore < 100) return null;
        return new double[]{bestP, bestPh};
    }

    /** Классификация одной клетки: цвет 0..7, EMPTY, SPECIAL или BLOCK. */
    static int classifyCell(Frame f, double cx, double cy, double pitch) {
        // 1) Углы клетки. Если в них видна плитка поля, значит клетка - часть поля и фишка круглая.
        //    Ящики и дыры занимают угол целиком, поэтому считаются непроходимыми (BLOCK).
        int off = (int) Math.round(pitch * 0.39);
        int okCorners = 0;
        for (int sx = -1; sx <= 1; sx += 2) {
            for (int sy = -1; sy <= 1; sy += 2) {
                int px = (int) Math.round(cx) + sx * off;
                int py = (int) Math.round(cy) + sy * off;
                int tot = 0, hit = 0;
                for (int dy = -3; dy <= 3; dy++) {
                    for (int dx = -3; dx <= 3; dx++) {
                        int x = px + dx, y = py + dy;
                        if (x < 0 || y < 0 || x >= f.w || y >= f.h) continue;
                        tot++;
                        if (bgish(f.px[y * f.w + x])) hit++;
                    }
                }
                if (tot > 0 && hit >= 0.6 * tot) okCorners++;
            }
        }
        if (okCorners < 2) {
            // Фишку могут закрывать соседние ящики или свечение подсказки - проверяем ещё кольцо вокруг фишки.
            int ringHit = 0, ringTot = 0;
            double rr = pitch * 0.50;
            for (int k = 0; k < 24; k++) {
                double ang = 2 * Math.PI * k / 24.0;
                int x = (int) Math.round(cx + rr * Math.cos(ang));
                int y = (int) Math.round(cy + rr * Math.sin(ang));
                if (x < 0 || y < 0 || x >= f.w || y >= f.h) continue;
                ringTot++;
                if (bgish(f.px[y * f.w + x])) ringHit++;
            }
            if (ringTot == 0 || ringHit < 0.30 * ringTot) return obstacleType(f, cx, cy, pitch);
        }

        // 2) Содержимое круга в центре клетки.
        int R = (int) Math.round(pitch * 0.37);
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        int diskN = 0, fgN = 0, colorful = 0;
        long sumMx = 0, sumMx2 = 0;
        int[] cnt = new int[8];
        long[] sumS = new long[8];
        int[] bins = new int[12];
        for (int dy = -R; dy <= R; dy++) {
            int y = icy + dy;
            if (y < 0 || y >= f.h) continue;
            for (int dx = -R; dx <= R; dx++) {
                if (dx * dx + dy * dy > R * R) continue;
                int x = icx + dx;
                if (x < 0 || x >= f.w) continue;
                diskN++;
                int c = f.px[y * f.w + x];
                if (bgish(c)) continue;
                fgN++;
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                int mx = Math.max(r, Math.max(g, b));
                sumMx += mx;
                sumMx2 += (long) mx * mx;
                int mn = Math.min(r, Math.min(g, b));
                int d = mx - mn;
                if (mx < 77 || d * 100 < 35 * mx) continue; // не яркий цвет (блики, тени, серое)
                float h;
                if (mx == r) {
                    h = 60f * (g - b) / d;
                    if (h < 0) h += 360f;
                } else if (mx == g) {
                    h = 120f + 60f * (b - r) / d;
                } else {
                    h = 240f + 60f * (r - g) / d;
                }
                if (h >= 360f) h -= 360f;
                colorful++;
                bins[(int) (h / 30f) % 12]++;
                int cls = hueClass(h);
                cnt[cls]++;
                sumS[cls] += (d * 100L) / mx;
            }
        }
        if (diskN == 0) return Board.BLOCK;
        if (fgN < 0.05 * diskN) return Board.EMPTY;
        if (colorful < 0.25 * fgN) return Board.BLOCK;
        long satSum = 0;
        for (int i = 0; i < 8; i++) satSum += sumS[i];
        if (satSum < 60L * colorful) {
            // Орех: оранжево-коричневый и бледнее фишек (блики, уменьшение экрана). Остальные бледные клетки - слоты целей.
            double mean = (double) sumMx / Math.max(1, fgN);
            double std = Math.sqrt(Math.max(0, (double) sumMx2 / Math.max(1, fgN) - mean * mean));
            // у ореха яркость сильно меняется (скорлупа, блики), у гладких слотов поля - почти нет
            if (std >= 18 && satSum >= 36L * colorful && (cnt[C_ORANGE] + cnt[C_RED]) >= 0.6 * colorful) return Board.NUT;
            return Board.BLOCK;
        }

        // Бустеры: фиолетовые (ракета, бомба, самолёт) или многоцветные (шар).
        if (cnt[C_PURPLE] >= 0.35 * colorful) return Board.SPECIAL;
        int diverse = 0;
        for (int i = 0; i < 12; i++) if (bins[i] >= 0.06 * colorful) diverse++;
        if (diverse >= 4) return Board.SPECIAL;

        int best = -1, bestN = -1;
        for (int i = 0; i < 8; i++) {
            if (i == C_PURPLE) continue;
            if (cnt[i] > bestN) {
                bestN = cnt[i];
                best = i;
            }
        }
        if (best == C_ORANGE) {
            double meanS = sumS[C_ORANGE] / (double) Math.max(1, cnt[C_ORANGE]);
            if (meanS < 75) return Board.NUT; // коричневый орех - не двигается
        }
        return best;
    }

    /** Тип препятствия, занимающего клетку целиком: коробка (оранжевая, ровная) или неопознанное. */
    private static int obstacleType(Frame f, double cx, double cy, double pitch) {
        int half = (int) Math.round(pitch * 0.25);
        int icx = (int) Math.round(cx), icy = (int) Math.round(cy);
        int tot = 0, crate = 0;
        for (int dy = -half; dy <= half; dy += 2) {
            for (int dx = -half; dx <= half; dx += 2) {
                int x = icx + dx, y = icy + dy;
                if (x < 0 || y < 0 || x >= f.w || y >= f.h) continue;
                int c = f.px[y * f.w + x];
                int r = (c >> 16) & 255, g = (c >> 8) & 255, b = c & 255;
                tot++;
                // цвет коробки на скриншотах: примерно (241,171,70), лёгкие вариации от света
                if (Math.abs(r - 241) <= 30 && Math.abs(g - 171) <= 34 && Math.abs(b - 70) <= 40) crate++;
            }
        }
        if (tot > 0 && crate >= 0.45 * tot) return Board.CRATE;
        return Board.BLOCK;
    }

    private static int hueClass(float h) {
        if (h >= 340f || h < 12f) return C_RED;
        if (h < 38f) return C_ORANGE;
        if (h < 75f) return C_YELLOW;
        if (h < 165f) return C_GREEN;
        if (h < 200f) return C_TEAL;
        if (h < 255f) return C_BLUE;
        if (h < 300f) return C_PURPLE;
        return C_PINK;
    }

    // ------------------------------------------------------------------------------------------
    // Вспомогательное для неизвестных экранов
    // ------------------------------------------------------------------------------------------

    /**
     * Ищет большую зелёную кнопку (Играть / Далее / Продолжить): самый большой связный зелёный блок на экране.
     * Мелкие зелёные предметы на поле (чашки) блоками такого размера не бывают. Возвращает {x, y} или null.
     */
    public static int[] findGreenButton(Frame f) {
        final int step = Math.max(2, (int) Math.round(f.w / 600.0));
        final int gw = f.w / step, gh = f.h / step;
        boolean[] green = new boolean[gw * gh];
        for (int gy = 0; gy < gh; gy++) {
            for (int gx = 0; gx < gw; gx++) {
                green[gy * gw + gx] = vividGreen(f.px[(gy * step) * f.w + gx * step]);
            }
        }
        // порог площади: около 0.7% экрана (кнопка "Играть" заметно больше, чашка заметно меньше)
        final int minCells = (int) (0.007 * gw * gh);
        boolean[] seen = new boolean[gw * gh];
        int[] stack = new int[gw * gh];
        int bestN = 0, bx1 = 0, by1 = 0, bx2 = 0, by2 = 0;
        for (int i = 0; i < gw * gh; i++) {
            if (!green[i] || seen[i]) continue;
            int sp = 0, n = 0;
            int x1 = gw, y1 = gh, x2 = 0, y2 = 0;
            stack[sp++] = i;
            seen[i] = true;
            while (sp > 0) {
                int cur = stack[--sp];
                int cx = cur % gw, cy = cur / gw;
                n++;
                if (cx < x1) x1 = cx;
                if (cx > x2) x2 = cx;
                if (cy < y1) y1 = cy;
                if (cy > y2) y2 = cy;
                if (cx > 0 && green[cur - 1] && !seen[cur - 1]) { seen[cur - 1] = true; stack[sp++] = cur - 1; }
                if (cx + 1 < gw && green[cur + 1] && !seen[cur + 1]) { seen[cur + 1] = true; stack[sp++] = cur + 1; }
                if (cy > 0 && green[cur - gw] && !seen[cur - gw]) { seen[cur - gw] = true; stack[sp++] = cur - gw; }
                if (cy + 1 < gh && green[cur + gw] && !seen[cur + gw]) { seen[cur + gw] = true; stack[sp++] = cur + gw; }
            }
            if (n > bestN) {
                bestN = n;
                bx1 = x1;
                by1 = y1;
                bx2 = x2;
                by2 = y2;
            }
        }
        if (bestN < minCells) return null;
        return new int[]{(bx1 + bx2) / 2 * step + step / 2, (by1 + by2) / 2 * step + step / 2};
    }
}
