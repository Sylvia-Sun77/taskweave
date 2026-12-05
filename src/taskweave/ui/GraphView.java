package taskweave.ui;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javafx.scene.layout.Pane;
import javafx.scene.paint.Color;
import javafx.scene.shape.CubicCurve;
import javafx.scene.shape.Line;
import javafx.scene.shape.Polygon;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import taskweave.graph.LayoutCalculator;
import taskweave.graph.ValidationResult;
import taskweave.model.Task;
import taskweave.model.Workflow;

// draws the dependency graph: one box per task, one arrow per "waits for" link
// e.g. Wash -> Chop -> Stir-fry, with Rice and Soup as single boxes in the first column
// inheritance: GraphView extends Pane, so it IS a Pane and MainApp can put it straight into a ScrollPane.
// Pane: a layout that does not arrange its children, every shape stays at the x, y we give it,
// which is what we need for drawing (other layouts like VBox would move the shapes)
public class GraphView extends Pane {

    // sizes in px (pixels)
    private static final double BOX_W = 130;        // width of one task box
    private static final double BOX_H = 36;         // height of one task box
    private static final double COL_GAP = 60;       // space between two columns (room for the arrows)
    private static final double ROW_GAP = 20;       // space between two boxes in the same column
    private static final double MARGIN = 20;        // empty space around the whole drawing
    private static final double CURVE_DROP = 50;    // how far a backward curve goes below the boxes

    // Color.web: make a color from a hex code like in CSS, e.g. "#c62828" is dark red
    private static final Color EDGE = Color.web("#666666");      // normal arrow: grey
    private static final Color BOX_FILL = Color.web("#f4f4f4");  // normal box: light grey inside
    private static final Color BOX_LINE = Color.web("#999999");  // normal box: grey border
    private static final Color RED = Color.web("#c62828");       // cycle arrows, borders and text
    private static final Color RED_FILL = Color.web("#fdecea");  // cycle box: light red inside

    // columns from the last valid check, reused when there is a cycle
    // (a cycle has no valid order, so LayoutCalculator can't compute columns; keeping the old ones
    // means the boxes don't jump around when the user adds the link that makes the cycle)
    private Map<String, Integer> lastLevels = new HashMap<>();

    // empty graph area with a white background
    public GraphView() {
        setStyle("-fx-background-color: white;");   // JavaFX CSS, same idea as CSS on a web page
    }

    // clears the old drawing and draws the workflow again
    // r is the checker's result: tells if the workflow is valid, its order, and the cycle (if any)
    public void show(Workflow w, ValidationResult r) {
        getChildren().clear();      // getChildren(): the list of shapes inside this Pane, remove them all
        if (w.isEmpty()) {
            // Text(x, y, text): y is the baseline (bottom of the letters), so +16 keeps the text inside the margin
            getChildren().add(new Text(MARGIN, MARGIN + 16, "No tasks yet"));
            setPrefSize(300, 80);   // small area: width 300, height 80
            return;
        }

        // step 1: pick a column (level) for every task
        Map<String, Integer> levels;
        if (r.isValid()) {
            // column = 0 for no prerequisites, otherwise 1 + deepest prerequisite
            // e.g. Wash 0, Chop 1, Stir-fry 2, Rice 0, Soup 0
            levels = LayoutCalculator.computeLevels(w, r.getOrder());
            lastLevels = levels;    // remember them for the next time there is a cycle
        } else {
            // invalid: reuse the old column of each task, a task that is new since then goes to column 0
            levels = new HashMap<>();
            for (Task t : w.getTasks()) {
                levels.put(t.getName(), lastLevels.getOrDefault(t.getName(), 0));
            }
        }

        // step 2: turn (column, row) into pixel coordinates
        // top-left corner of each box: column from levels, row = how many are already in that column
        // e.g. in the cooking sample: Wash (col 0, row 0) -> x 20, y 20; Chop (col 1, row 0) -> x 210, y 20;
        // Rice (col 0, row 1) -> x 20, y 76   (one column = 130 + 60 = 190 px, one row = 36 + 20 = 56 px)
        Map<Integer, Integer> rowsUsed = new HashMap<>();   // column -> boxes already placed in it
        Map<String, double[]> pos = new HashMap<>();        // task name -> {x, y} of its top-left corner
        int maxCol = 0;     // biggest column and row count, used at the end for the drawing size
        int maxRows = 0;
        for (Task t : w.getTasks()) {
            int col = levels.get(t.getName());
            int row = rowsUsed.getOrDefault(col, 0);    // first box in a column gets row 0
            rowsUsed.put(col, row + 1);
            double x = MARGIN + col * (BOX_W + COL_GAP);
            double y = MARGIN + row * (BOX_H + ROW_GAP);
            pos.put(t.getName(), new double[] { x, y });
            maxCol = Math.max(maxCol, col);
            maxRows = Math.max(maxRows, row + 1);
        }

        // step 3: draw the arrows
        // edges first so the boxes are drawn on top of them
        // (in a Pane, a child added later is painted over the ones added before)
        List<String> cycle = r.getCycle();      // empty when there is no cycle
        boolean hasCurve = false;               // true if any curve was drawn, needs extra height below
        for (Task t : w.getTasks()) {
            // one arrow for each prerequisite p, pointing from p to t (p must finish before t starts)
            for (String p : t.getPrerequisites()) {
                double[] from = pos.get(p);
                double[] to = pos.get(t.getName());
                // skip a prerequisite that has no box (not a task in this workflow), nothing to point from
                if (from == null) {
                    continue;
                }
                Color c = isCycleEdge(cycle, p, t.getName()) ? RED : EDGE;
                if (levels.get(t.getName()) > levels.get(p)) {
                    // normal case: t is in a later column, so draw a straight arrow
                    // from the middle of p's right side to the middle of t's left side
                    drawArrow(from[0] + BOX_W, from[1] + BOX_H / 2, to[0], to[1] + BOX_H / 2, c);
                } else {
                    // t is in the same or an earlier column (only happens with a cycle and the old columns),
                    // e.g. Wash waits for Stir-fry: a straight line would go backwards through the boxes,
                    // so go around underneath with a curve instead
                    drawCurve(from, to, c);
                    hasCurve = true;
                }
            }
        }

        // step 4: draw the boxes and their labels
        for (Task t : w.getTasks()) {
            double[] p = pos.get(t.getName());
            boolean red = cycle.contains(t.getName());     // tasks on the cycle are shown in red
            // Rectangle(x, y, width, height): x, y is the top-left corner
            Rectangle box = new Rectangle(p[0], p[1], BOX_W, BOX_H);
            box.setArcWidth(10);        // rounded corners
            box.setArcHeight(10);
            box.setFill(red ? RED_FILL : BOX_FILL);     // fill = inside color
            box.setStroke(red ? RED : BOX_LINE);        // stroke = border color

            // label: name and duration, e.g. "Chop  10"
            Text label = new Text(shorten(t.getName()) + "  " + t.getDuration());
            label.setFill(red ? RED : Color.BLACK);
            // center the text: getLayoutBounds() gives the size the text takes, so
            // left edge = box x + (empty space left over) / 2
            double textW = label.getLayoutBounds().getWidth();
            label.setX(p[0] + (BOX_W - textW) / 2);
            // y is the baseline, so put it a little (4 px) below the middle of the box to look centered
            label.setY(p[1] + BOX_H / 2 + 4);
            getChildren().addAll(box, label);   // box first, so the label is on top of it
        }

        // step 5: tell the ScrollPane how big the drawing is
        // width: margins on both sides + every column with its gap, minus the gap after the last column
        // e.g. cooking sample has 3 columns: 40 + 3 * 190 - 60 = 550
        double width = MARGIN * 2 + (maxCol + 1) * (BOX_W + COL_GAP) - COL_GAP;
        // height: margins + every row with its gap, plus room for the curves under the boxes
        double height = MARGIN * 2 + maxRows * (BOX_H + ROW_GAP) + (hasCurve ? CURVE_DROP : 0);
        setPrefSize(width, height);
        // min size too, so the ScrollPane shows scroll bars instead of squeezing the drawing smaller
        setMinSize(width, height);
    }

    // true when p -> t is one of the steps around the cycle
    // the cycle list is in execution order, e.g. [Wash, Chop, Stir-fry] means
    // Wash -> Chop -> Stir-fry -> Wash, so p -> t is on the cycle when t comes right after p.
    // % cycle.size() wraps around at the end, so the last step Stir-fry -> Wash also counts
    private boolean isCycleEdge(List<String> cycle, String p, String t) {
        int i = cycle.indexOf(p);   // -1 if p is not on the cycle
        return i >= 0 && cycle.get((i + 1) % cycle.size()).equals(t);
    }

    // straight arrow from (x1, y1) to (x2, y2), with the arrow head at (x2, y2)
    private void drawArrow(double x1, double y1, double x2, double y2, Color c) {
        // Line(startX, startY, endX, endY)
        Line line = new Line(x1, y1, x2, y2);
        line.setStroke(c);
        // atan2(dy, dx): the angle of the line's direction in radians (0 = pointing right),
        // so the arrow head turns to follow the line, e.g. a line going down-right gets a head pointing down-right.
        // note: in JavaFX y grows downward, so a positive angle means turning clockwise
        getChildren().addAll(line, arrowHead(x2, y2, Math.atan2(y2 - y1, x2 - x1), c));
    }

    // an edge that points back to an earlier column, drawn as a dashed curve under the boxes
    private void drawCurve(double[] from, double[] to, Color c) {
        // start: bottom middle of the prerequisite box, end: bottom middle of the task box
        double sx = from[0] + BOX_W / 2;
        double sy = from[1] + BOX_H;
        double ex = to[0] + BOX_W / 2;
        double ey = to[1] + BOX_H;
        // lowest point the curve is pulled to: 50 px below the lower of the two boxes
        double low = Math.max(sy, ey) + CURVE_DROP;
        // CubicCurve(startX, startY, control1X, control1Y, control2X, control2Y, endX, endY)
        // the two control points sit straight below the start and the end, so the curve
        // goes down from the start, runs along underneath, and comes back up into the end box (a U shape)
        CubicCurve curve = new CubicCurve(sx, sy, sx, low, ex, low, ex, ey);
        curve.setFill(Color.TRANSPARENT);   // a curve is filled black by default, we only want the line
        curve.setStroke(c);
        curve.getStrokeDashArray().addAll(6.0, 4.0);    // dashed line: 6 px drawn, 4 px gap, repeated
        // -PI / 2 = pointing straight up (y grows downward), the curve enters the box from below
        getChildren().addAll(curve, arrowHead(ex, ey, -Math.PI / 2, c));
    }

    // a small triangle with its tip at (x, y), pointing in the direction of angle
    private Polygon arrowHead(double x, double y, double angle, Color c) {
        double len = 10;    // from the tip back to the base of the triangle
        double half = 5;    // half the width of the base, so the base is 10 px wide
        // (cos(angle), sin(angle)) is one step in the arrow's direction,
        // so going len steps backwards from the tip gives (bx, by), the middle of the base
        double bx = x - len * Math.cos(angle);
        double by = y - len * Math.sin(angle);
        // (sin(angle), -cos(angle)) is the direction at a right angle (90 degrees) to the arrow,
        // so the two base corners are half px to each side of (bx, by)
        // e.g. angle 0 (pointing right), tip (210, 38): base middle (200, 38), corners (200, 33) and (200, 43)
        // Polygon(x1, y1, x2, y2, x3, y3): connects the points in order, 3 points = triangle
        Polygon head = new Polygon(
                x, y,
                bx + half * Math.sin(angle), by - half * Math.cos(angle),
                bx - half * Math.sin(angle), by + half * Math.cos(angle));
        head.setFill(c);
        return head;
    }

    // long names don't fit in a 130 px box, so keep the first 10 letters and add "..."
    // e.g. "Prepare ingredients" -> "Prepare in..."
    private String shorten(String name) {
        return name.length() > 12 ? name.substring(0, 10) + "..." : name;
    }
}
