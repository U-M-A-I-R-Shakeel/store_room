import com.google.zxing.BarcodeFormat;
import com.google.zxing.MultiFormatWriter;
import com.google.zxing.common.BitMatrix;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.File;

/**
 * Draws sample shelf labels for testing the scanner (all sample data).
 *
 *   java -Djava.awt.headless=true -cp core-3.5.3.jar tools/MakeLabels.java
 *
 * core-3.5.3.jar is ZXing: https://repo1.maven.org/maven2/com/google/zxing/core/3.5.3/core-3.5.3.jar
 * Writes one PNG per label, plus sheet.png with all of them, to docs/sample-labels/.
 */
public class MakeLabels {
    record Label(String file, String value, BarcodeFormat format, String caption) {}

    static final Label[] LABELS = {
        new Label("STA-001", "STA-001", BarcodeFormat.CODE_128, "STA-001  A4 copy paper 80 gsm"),
        new Label("SPO-003", "SPO-003", BarcodeFormat.CODE_128, "SPO-003  Cricket bat"),
        new Label("LAB-005-qr", "LAB-005", BarcodeFormat.QR_CODE, "LAB-005  Bunsen burner (QR)"),
        new Label("unknown-STA-999", "STA-999", BarcodeFormat.CODE_128, "STA-999  unknown code: should show an error"),
        new Label("not-a-label-ean13", "5901234123457", BarcodeFormat.EAN_13, "Product barcode: should say it isn't a label"),
    };

    public static void main(String[] args) throws Exception {
        File dir = new File("docs/sample-labels");
        dir.mkdirs();
        BufferedImage[] images = new BufferedImage[LABELS.length];
        for (int i = 0; i < LABELS.length; i++) {
            images[i] = draw(LABELS[i]);
            ImageIO.write(images[i], "png", new File(dir, LABELS[i].file() + ".png"));
        }
        int width = 0, height = 0;
        for (BufferedImage image : images) {
            width = Math.max(width, image.getWidth());
            height += image.getHeight();
        }
        BufferedImage sheet = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D g = sheet.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, width, height);
        int y = 0;
        for (BufferedImage image : images) {
            g.drawImage(image, (width - image.getWidth()) / 2, y, null);
            y += image.getHeight();
        }
        g.dispose();
        ImageIO.write(sheet, "png", new File(dir, "sheet.png"));
        System.out.println("Wrote " + LABELS.length + " labels and sheet.png to " + dir);
    }

    static BufferedImage draw(Label label) throws Exception {
        boolean qr = label.format() == BarcodeFormat.QR_CODE;
        BitMatrix matrix = new MultiFormatWriter().encode(label.value(), label.format(), qr ? 300 : 600, qr ? 300 : 180);
        int pad = 40, captionHeight = 60;
        BufferedImage image = new BufferedImage(matrix.getWidth() + 2 * pad, matrix.getHeight() + 2 * pad + captionHeight,
            BufferedImage.TYPE_INT_RGB);
        Graphics2D g = image.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, image.getWidth(), image.getHeight());
        g.setColor(Color.BLACK);
        for (int x = 0; x < matrix.getWidth(); x++) {
            for (int y = 0; y < matrix.getHeight(); y++) {
                if (matrix.get(x, y)) g.fillRect(x + pad, y + pad, 1, 1);
            }
        }
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, 24));
        int textWidth = g.getFontMetrics().stringWidth(label.caption());
        g.drawString(label.caption(), (image.getWidth() - textWidth) / 2, pad + matrix.getHeight() + 40);
        g.dispose();
        return image;
    }
}
