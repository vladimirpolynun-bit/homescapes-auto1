import com.homebot.core.*;
import com.homebot.core.Frame;
import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.File;
import java.util.List;
import java.util.Random;

public class ShowMove {
    public static void main(String[] a) throws Exception {
        BufferedImage img = ImageIO.read(new File(a[0]));
        int w = img.getWidth(), h = img.getHeight();
        int[] px = new int[w * h];
        img.getRGB(0, 0, w, h, px, 0, w);
        Board b = Vision.parseBoard(new Frame(px, w, h));
        System.out.print(b.dump());
        List<MoveFinder.Move> mv = MoveFinder.rank(b.g, new Random(1));
        Graphics2D g = img.createGraphics();
        g.setStroke(new BasicStroke(10));
        for (int i = Math.min(2, mv.size() - 1); i >= 0; i--) {
            MoveFinder.Move m = mv.get(i);
            System.out.println(i + ": " + m);
            g.setColor(i == 0 ? Color.BLACK : Color.GRAY);
            g.drawLine((int) b.cx(m.c1), (int) b.cy(m.r1), (int) b.cx(m.c2), (int) b.cy(m.r2));
            g.fillOval((int) b.cx(m.c1) - 16, (int) b.cy(m.r1) - 16, 32, 32);
        }
        g.dispose();
        ImageIO.write(img, "png", new File(a[1]));
    }
}
