import com.homebot.core.*;
import com.homebot.core.Frame;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;

/** Проверка распознавания экранов и поля на реальных скриншотах. */
public class VisionTest {
    static Frame load(String path) throws Exception {
        BufferedImage img = ImageIO.read(new File(path));
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        img.getRGB(0, 0, w, h, px, 0, w);
        return new Frame(px, w, h);
    }

    static int failures = 0;

    static void check(boolean ok, String what) {
        System.out.println((ok ? "  OK   " : "  FAIL ") + what);
        if (!ok) failures++;
    }

    public static void main(String[] args) throws Exception {
        String dir = args[0];
        String out = args[1];
        String[][] cases = {
                {"14130.jpg", "MAP"}, {"14131.jpg", "POPUP_LEVEL"}, {"14132.jpg", "LEVEL"},
                {"14133.jpg", "LEVEL"}, {"14134.jpg", "MAP"}, {"14135.jpg", "POPUP_PUZZLE"}};
        for (String[] cs : cases) {
            Frame f = load(dir + "/" + cs[0]);
            long t0 = System.nanoTime();
            Vision.Screen s = Vision.classify(f);
            long t1 = System.nanoTime();
            System.out.println(cs[0] + " -> " + s + " (" + (t1 - t0) / 1000000.0 + " ms)");
            check(s.name().equals(cs[1]), "screen = " + cs[1]);
            if (s == Vision.Screen.LEVEL) {
                long t2 = System.nanoTime();
                Board b = Vision.parseBoard(f);
                long t3 = System.nanoTime();
                check(b != null, "board parsed (" + (t3 - t2) / 1000000.0 + " ms)");
                if (b == null) continue;
                System.out.println("  grid " + b.rows + "x" + b.cols + " x0=" + b.x0 + " y0=" + b.y0 + " pitch=" + b.pitch);
                System.out.print(b.dump());
                // рисуем разметку для глаз
                BufferedImage img = ImageIO.read(new File(dir + "/" + cs[0]));
                Graphics2D g2 = img.createGraphics();
                g2.setFont(new Font("SansSerif", Font.BOLD, 34));
                for (int r = 0; r < b.rows; r++) {
                    for (int c = 0; c < b.cols; c++) {
                        int t = b.g[r][c];
                        String lab = t == Board.EMPTY ? "." : t == Board.SPECIAL ? "*" : t == Board.BLOCK ? "#" : String.valueOf((char) ('A' + t));
                        g2.setColor(Color.BLACK);
                        g2.drawString(lab, (int) b.cx(c) - 10 + 2, (int) b.cy(r) + 12 + 2);
                        g2.setColor(Color.WHITE);
                        g2.drawString(lab, (int) b.cx(c) - 10, (int) b.cy(r) + 12);
                    }
                }
                g2.dispose();
                ImageIO.write(img, "png", new File(out + "/annot_" + cs[0].replace(".jpg", ".png")));
            }
        }
        System.out.println(failures == 0 ? "ALL VISION CHECKS PASSED" : (failures + " FAILURES"));
        System.exit(failures == 0 ? 0 : 1);
    }
}
