package worldline.profiling;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * A self-contained SVG flame graph from folded stacks (`frame;frame;... COUNT`, root first). A frame reads
 * `OWNER:Class.method`: the owner colours it (the game green, the JDK grey, the harness lilac, a loader gold,
 * each mod one warm hue of its own), and every box carries its frame, sample count and share as a tooltip.
 */
public final class FlameGraph {
    static final int WIDTH = 1180, ROW = 17;
    static final double MIN_PX = 0.6D, CHAR_PX = 6.6D;

    private FlameGraph() {
    }

    public static String svg(String folded, String title) {
        Node root = new Node("all");
        for (String line : folded.split("\n")) {
            int space = line.lastIndexOf(' ');
            if (space <= 0)
                continue;
            long count = Long.parseLong(line.substring(space + 1).trim());
            root.value += count;
            Node node = root;
            for (String frame : line.substring(0, space).split(";")) {
                Node child = node.children.get(frame);
                if (child == null)
                    node.children.put(frame, child = new Node(frame));
                child.value += count;
                node = child;
            }
        }
        List<Object[]> boxes = new ArrayList<Object[]>();
        int depth = root.value == 0 ? 0 : walk(root, root.value, 10D, 0, boxes);
        int height = (depth + 1) * ROW + 40;
        StringBuilder out = new StringBuilder();
        out.append("<svg xmlns=\"http://www.w3.org/2000/svg\" width=\"").append(WIDTH + 20).append("\" height=\"")
                .append(height).append("\" viewBox=\"0 0 ").append(WIDTH + 20).append(' ').append(height)
                .append("\" font-family=\"monospace\" font-size=\"11\">\n");
        out.append("<text x=\"10\" y=\"16\" font-size=\"13\">").append(escape(title)).append(" (").append(root.value)
                .append(" samples)</text>\n");
        for (Object[] box : boxes) {
            Node node = (Node) box[0];
            double x = (Double) box[1], width = (Double) box[3];
            int y = height - ((Integer) box[2] + 1) * ROW - 4;
            double share = node.value / (double) root.value;
            out.append("<g><title>").append(escape(node.name)).append(' ').append(node.value).append(" (")
                    .append(String.format(Locale.ROOT, "%.1f%%", share * 100D)).append(")</title><rect x=\"")
                    .append(fmt(x)).append("\" y=\"").append(y).append("\" width=\"").append(fmt(width))
                    .append("\" height=\"").append(ROW - 1).append("\" fill=\"")
                    .append(node == root ? "#e0e0e0" : colour(node.name)).append("\" rx=\"2\"/>");
            if (width > 20D)
                out.append("<text x=\"").append(fmt(x + 3D)).append("\" y=\"").append(y + 12).append("\">")
                        .append(escape(label(node.name, width))).append("</text>");
            out.append("</g>\n");
        }
        return out.append("</svg>\n").toString();
    }

    private static int walk(Node node, long total, double x, int level, List<Object[]> boxes) {
        double width = WIDTH * node.value / (double) total;
        if (width < MIN_PX)
            return 0;
        boxes.add(new Object[] {node, x, level, width});
        int depth = level;
        double offset = x;
        for (Node child : node.children.values()) {
            depth = Math.max(depth, walk(child, total, offset, level + 1, boxes));
            offset += WIDTH * child.value / (double) total;
        }
        return depth;
    }

    /** The owner's colour: fixed for the game, the JDK, the harness and loaders; a hashed warm hue per mod. */
    static String colour(String frame) {
        int colon = frame.indexOf(':');
        String owner = colon < 0 ? frame : frame.substring(0, colon);
        if (owner.equals("minecraft"))
            return "#8fb996";
        if (owner.equals("jdk"))
            return "#c8c8c8";
        if (owner.equals("harness"))
            return "#b8b0d8";
        if (owner.equals("loader"))
            return "#d9c27a";
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(owner.getBytes(StandardCharsets.UTF_8));
            int hue = (((digest[0] & 0xff) << 8) | (digest[1] & 0xff)) % 40;
            return "hsl(" + hue + ", 78%, 62%)";
        } catch (NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    private static String label(String name, double width) {
        if (name.length() * CHAR_PX < width - 4D)
            return name;
        int keep = Math.max(0, (int) ((width - 4D) / CHAR_PX) - 1);
        return name.substring(0, Math.min(keep, name.length())) + "…";
    }

    static String escape(String text) {
        return text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
                .replace("'", "&#x27;");
    }

    private static String fmt(double value) {
        return String.format(Locale.ROOT, "%.1f", value);
    }

    private static final class Node {
        final String name;
        long value;
        final Map<String, Node> children = new TreeMap<String, Node>();

        Node(String name) {
            this.name = name;
        }
    }
}
