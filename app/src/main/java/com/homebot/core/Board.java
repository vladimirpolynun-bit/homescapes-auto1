package com.homebot.core;

/**
 * Разобранное игровое поле.
 * Значения клеток: 0..7 - обычные фишки (цвет), EMPTY - пустая клетка поля,
 * SPECIAL - бустер (ракета, бомба, шар и т.п.), BLOCK - всё, что нельзя двигать
 * (ящики, орехи, дыры в форме поля, неопознанное).
 */
public final class Board {
    public static final int EMPTY = -1;
    public static final int SPECIAL = -2;
    public static final int BLOCK = -3;   // неопознанное препятствие
    public static final int CRATE = -4;   // коробка/ящик: ломается совпадениями рядом
    public static final int NUT = -5;     // орех: ломается только взрывом бустера рядом

    public final int rows;
    public final int cols;
    public final double x0;
    public final double y0;
    public final double pitch;
    public final int[][] g;

    public Board(int rows, int cols, double x0, double y0, double pitch, int[][] g) {
        this.rows = rows;
        this.cols = cols;
        this.x0 = x0;
        this.y0 = y0;
        this.pitch = pitch;
        this.g = g;
    }

    /** Центр клетки по X в пикселях экрана. */
    public double cx(int c) {
        return x0 + pitch * (c + 0.5);
    }

    /** Центр клетки по Y в пикселях экрана. */
    public double cy(int r) {
        return y0 + pitch * (r + 0.5);
    }

    public static boolean isPiece(int t) {
        return t >= 0;
    }

    /** Любое препятствие (то, что нельзя двигать). */
    public static boolean isObstacle(int t) {
        return t <= BLOCK;
    }

    public static boolean canSwap(int t) {
        return t >= 0 || t == SPECIAL;
    }

    /** Хэш содержимого поля - по нему узнаём, изменилось ли поле. */
    public int signature() {
        int h = 17 + rows * 131 + cols;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                h = h * 31 + g[r][c];
            }
        }
        return h;
    }

    /** Сколько клеток отличается от другого поля (при разных размерах - очень много). */
    public static int diff(int[][] a, int[][] b) {
        if (a == null || b == null || a.length != b.length || a[0].length != b[0].length) return 1 << 20;
        int n = 0;
        for (int r = 0; r < a.length; r++) {
            for (int c = 0; c < a[0].length; c++) {
                if (a[r][c] != b[r][c]) n++;
            }
        }
        return n;
    }

    public static int[][] copyOf(int[][] g) {
        int[][] o = new int[g.length][];
        for (int i = 0; i < g.length; i++) o[i] = g[i].clone();
        return o;
    }

    /** true, если нет фишек, зависших над пустой клеткой (то есть падение закончилось). */
    public boolean gravityOk() {
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows - 1; r++) {
                if (canSwap(g[r][c]) && g[r + 1][c] == EMPTY) return false;
            }
        }
        return true;
    }

    /** Как gravityOk(), но клетки из ignore (постоянные "дыры" под фишками) не считаются. */
    public boolean gravityOk(boolean[][] ignore) {
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows - 1; r++) {
                if (canSwap(g[r][c]) && g[r + 1][c] == EMPTY && !(ignore != null && ignore[r][c])) return false;
            }
        }
        return true;
    }

    /** Клетки с фишкой над пустой клеткой. */
    public boolean[][] gravityViolations() {
        boolean[][] v = new boolean[rows][cols];
        for (int c = 0; c < cols; c++) {
            for (int r = 0; r < rows - 1; r++) {
                if (canSwap(g[r][c]) && g[r + 1][c] == EMPTY) v[r][c] = true;
            }
        }
        return v;
    }

    public int countSwappable() {
        int n = 0;
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                if (canSwap(g[r][c])) n++;
            }
        }
        return n;
    }

    public String dump() {
        StringBuilder sb = new StringBuilder();
        for (int r = 0; r < rows; r++) {
            for (int c = 0; c < cols; c++) {
                int t = g[r][c];
                char ch;
                if (t == EMPTY) ch = '.';
                else if (t == SPECIAL) ch = '*';
                else if (t == BLOCK) ch = '#';
                else if (t == CRATE) ch = 'X';
                else if (t == NUT) ch = 'N';
                else ch = (char) ('A' + t);
                sb.append(ch).append(' ');
            }
            sb.append('\n');
        }
        return sb.toString();
    }
}
