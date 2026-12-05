package taskweave.ui;

import java.util.List;

import javafx.geometry.Insets;
import javafx.scene.control.Label;
import javafx.scene.control.ScrollPane;
import javafx.scene.layout.HBox;
import javafx.scene.layout.Pane;
import javafx.scene.layout.VBox;
import javafx.scene.paint.Color;
import javafx.scene.shape.Line;
import javafx.scene.shape.Rectangle;
import javafx.scene.text.Text;
import taskweave.scheduler.ScheduleResult;
import taskweave.scheduler.ScheduledSegment;

// the schedule panel: a Gantt chart (one row per worker, one bar per task) plus the numbers under it
// extends VBox (inheritance): a ScheduleView IS a VBox, so MainApp can put it in the window like any other node,
// and the panel's children are stacked from top to bottom (title, chart, metrics, ...)
public class ScheduleView extends VBox {

    // chart sizes in pixels (static final: constants shared by every ScheduleView)
    private static final double LABEL_W = 80;   // space on the left for "Worker 1", "Worker 2", ...; bars start after it
    private static final double CHART_W = 640;  // width used by the bars; the slowest rule's total time fills all of it
    private static final double ROW_H = 32;     // height of one worker row (bar + gap to the next row)
    private static final double BAR_H = 24;     // height of one bar, so 32 - 24 = 8 px gap between rows
    private static final double TOP = 6;        // empty space above the first row
    // the chart area is at most this tall (5 workers fit), more workers scroll inside it,
    // so the dependency graph above keeps its space
    private static final double MAX_VIEW_H = 200;

    // Color.web("#rrggbb"): make a color from a hex code, like in CSS
    private static final Color BAR_FILL = Color.web("#dbe8f7");  // light blue inside a bar
    private static final Color BAR_LINE = Color.web("#3d6fb5");  // darker blue for the bar border and the end line
    private static final Color BAR_TEXT = Color.web("#1f3f6b");  // dark blue task name on a bar
    private static final Color QUIET = Color.web("#666666");     // gray for less important text
    private static final Color BEST_TEXT = Color.web("#2e7d32"); // green for the suggested plan

    // Pane: a plain container that does no layout, each child stays at the x, y we give it
    // (needed here because every bar is placed by its start time and worker row)
    private final Pane chart = new Pane();
    // ScrollPane: shows part of a bigger node and adds scroll bars for the rest
    private final ScrollPane chartScroll = new ScrollPane(chart);
    // the labels are data fields (not local variables), so show() can change their text on every run
    private final Label totalLabel = new Label();
    private final Label idleLabel = new Label();
    private final Label waitLabel = new Label();
    // e.g. "Input order: 65 min | Longest task first: 50 min | Longest task first saves 15 min"
    private final Label compareLabel = new Label();
    // the fastest worker count + rule found by Simulator.findBest
    private final Label bestLabel = new Label();
    // how the idle time above was worked out, written as the formula with this run's numbers
    private final Label idleFormula = new Label();
    // e.g. "Workers 4-100 get no tasks", shown next to the title when some rows are empty
    private final Label emptyNote = new Label();

    // build the panel once; the chart itself is drawn later by show() or showMessage()
    public ScheduleView() {
        setSpacing(8);                  // 8 px between the stacked children of this VBox
        setPadding(new Insets(10));     // Insets(10): 10 px of empty space on all four sides
        Label title = new Label("Schedule");
        title.setStyle("-fx-font-weight: bold;");   // setStyle: JavaFX CSS written inline
        // HBox: put nodes in one row, 24 px between them
        HBox metrics = new HBox(24, totalLabel, idleLabel, waitLabel);
        compareLabel.setTextFill(QUIET);
        emptyNote.setTextFill(QUIET);
        HBox titleRow = new HBox(16, title, emptyNote);
        // transparent so the ScrollPane doesn't paint its own gray background around the chart
        chartScroll.setStyle("-fx-background-color: transparent;");
        bestLabel.setTextFill(BEST_TEXT);
        bestLabel.setStyle("-fx-font-weight: bold;");
        idleFormula.setTextFill(QUIET);
        // order here = order on screen, top to bottom
        getChildren().addAll(titleRow, chartScroll, metrics, idleFormula, compareLabel, bestLabel);
    }

    // current = the rule picked in the toolbar, all = every rule for the comparison line,
    // best = the fastest plan over every worker count and rule
    // draws the Gantt chart for current and fills in all the labels under it
    public void show(ScheduleResult current, List<ScheduleResult> all, ScheduleResult best) {
        chart.getChildren().clear();    // remove the old drawing before drawing the new one

        // same scale for every rule, so switching rules shows bars getting shorter or longer
        // start at 1, not 0, so the division below never divides by 0
        int max = 1;
        for (ScheduleResult r : all) {
            max = Math.max(max, r.getTotalTime());
        }
        // scale = how many pixels one minute takes
        // e.g. slowest rule takes 65 min: 640 / 65 = about 9.8 px per minute, so a 10-min Chop bar is about 98 px wide
        double scale = CHART_W / max;
        int workers = current.getWorkerCount();

        // one "Worker n" name at the left of each row
        for (int i = 0; i < workers; i++) {
            // Text(x, y, string): y is the baseline (bottom of the letters), not the top,
            // so row top + half a bar + 4 puts the text about in the middle of the row
            // e.g. 3 workers: names at y = 22, 54, 86
            Text name = new Text(0, TOP + i * ROW_H + BAR_H / 2 + 4, "Worker " + (i + 1));
            name.setFill(QUIET);
            chart.getChildren().add(name);
        }

        // one bar for each task the Simulator placed
        for (ScheduledSegment s : current.getSegments()) {
            // x of a bar = left label space + start minute * pixels per minute
            double x = LABEL_W + s.getStart() * scale;
            // width of a bar = how many minutes the task takes * pixels per minute
            double w = (s.getEnd() - s.getStart()) * scale;
            // y of a bar = TOP + worker row * ROW_H (worker index starts at 0, so Worker 1 is at y = 6)
            double y = TOP + s.getWorkerIndex() * ROW_H;
            // Rectangle(x, y, width, height): x + 1 and w - 2 leave a 1 px gap on each side,
            // so two tasks back to back on one worker (e.g. Wash then Chop) still look like two bars;
            // Math.max(1, ...) keeps a very short task at least 1 px wide
            Rectangle bar = new Rectangle(x + 1, y, Math.max(1, w - 2), BAR_H);
            // setArcWidth / setArcHeight: round the corners (6 px)
            bar.setArcWidth(6);
            bar.setArcHeight(6);
            bar.setFill(BAR_FILL);      // inside color
            bar.setStroke(BAR_LINE);    // border color
            chart.getChildren().add(bar);

            Text label = new Text(s.getTaskName());
            label.setFill(BAR_TEXT);
            // getLayoutBounds().getWidth(): how many pixels wide the text is with its current font
            double textW = label.getLayoutBounds().getWidth();
            // only write the name when it fits inside the bar
            // (- 6 keeps a little space so the text doesn't touch the border)
            if (textW < w - 6) {
                label.setX(x + (w - textW) / 2);    // center the text in the bar
                label.setY(y + BAR_H / 2 + 4);      // same middle-of-row baseline as the worker names
                chart.getChildren().add(label);
            }
        }

        // time axis: a line just under the last worker row
        double axisY = TOP + workers * ROW_H + 2;
        // Line(startX, startY, endX, endY): from where the bars start to the right end of the chart
        Line axis = new Line(LABEL_W, axisY, LABEL_W + CHART_W, axisY);
        axis.setStroke(QUIET);
        chart.getChildren().add(axis);

        // minutes between two tick numbers, bigger for long schedules so the numbers don't overlap
        // e.g. 65 min -> 0, 10, 20, ... 60; 250 min -> every 20; 500 min -> every 50
        int step = max > 300 ? 50 : (max > 100 ? 20 : 10);
        for (int v = 0; v <= max; v += step) {
            Text tick = new Text(String.valueOf(v));
            tick.setFill(QUIET);
            // x of minute v, minus half the text width, so the number is centered under that minute
            tick.setX(LABEL_W + v * scale - tick.getLayoutBounds().getWidth() / 2);
            tick.setY(axisY + 16);  // 16 px below the axis line
            chart.getChildren().add(tick);
        }

        // dashed line where the current rule finishes
        // (the slowest rule ends at the right edge, a faster rule ends before it)
        double endX = LABEL_W + current.getTotalTime() * scale;
        Line end = new Line(endX, TOP - 4, endX, axisY);
        end.setStroke(BAR_LINE);
        // getStrokeDashArray: list of dash lengths, 4.0, 4.0 = 4 px line, 4 px gap, repeated
        end.getStrokeDashArray().addAll(4.0, 4.0);
        chart.getChildren().add(end);

        // whole chart height = axis + room for the tick numbers under it
        double height = axisY + 24;
        // a Pane doesn't work out its size from where its children are drawn, so tell it how big the drawing is
        // (+ 30 so the last tick number at the right edge isn't cut off); the ScrollPane uses this size
        chart.setPrefSize(LABEL_W + CHART_W + 30, height);
        chart.setMinHeight(height);
        fitView(height);

        totalLabel.setText("Total time: " + current.getTotalTime() + " min");
        idleLabel.setText("Worker idle time: " + current.getIdleTime() + " min");
        // String.format("%.1f", ...): show the double with 1 decimal place, e.g. 3.3333 -> "3.3"
        waitLabel.setText("Average wait: " + String.format("%.1f", current.getAverageWait()) + " min");
        idleFormula.setText(idleFormulaText(current));
        compareLabel.setText(compareText(all));
        bestLabel.setText(bestText(current, best));
        emptyNote.setText(emptyRowsText(current));
    }

    // e.g. "Idle time = 2 workers x 65 min - 90 min of work = 40 min"
    // the Simulator computes idle = workers x total time - total work,
    // so the total work can be read back from the result instead of adding the tasks up again
    private String idleFormulaText(ScheduleResult r) {
        int workers = r.getWorkerCount();
        int total = r.getTotalTime();
        int work = workers * total - r.getIdleTime();
        // ternary ( ? : ): "1 worker" but "2 workers"
        return "Idle time = " + workers + (workers == 1 ? " worker" : " workers") + " x " + total
                + " min - " + work + " min of work = " + r.getIdleTime() + " min";
    }

    // e.g. "Suggested: 3 workers, Input order -> 40 min (25 min faster than now)"
    private String bestText(ScheduleResult current, ScheduleResult best) {
        String workers = best.getWorkerCount() == 1 ? "1 worker" : best.getWorkerCount() + " workers";
        String text = "Suggested: " + workers + ", " + best.getStrategyName() + " -> " + best.getTotalTime() + " min";
        // how many minutes the suggested plan saves compared to what is on screen now
        int faster = current.getTotalTime() - best.getTotalTime();
        if (faster > 0) {
            return text + " (" + faster + " min faster than now)";
        }
        // same time as now: either this is the suggested plan, or it uses more workers than needed
        if (current.getWorkerCount() > best.getWorkerCount()) {
            return text + " (same time with fewer workers)";
        }
        return text + " (you are using it)";
    }

    // called by MainApp instead of show() when there is no schedule to draw
    // (no tasks yet, or the dependencies have a problem): show the message and reset every number to "-"
    public void showMessage(String message) {
        Text t = new Text(0, 20, message);
        t.setFill(QUIET);
        // setAll: remove the old chart and put only the message in, in one call
        chart.getChildren().setAll(t);
        // a small 40 px tall area is enough for one line of text
        chart.setPrefSize(LABEL_W + CHART_W + 30, 40);
        chart.setMinHeight(40);
        fitView(40);
        // "-" instead of old numbers, so the user doesn't think the last schedule is still valid
        totalLabel.setText("Total time: -");
        idleLabel.setText("Worker idle time: -");
        waitLabel.setText("Average wait: -");
        compareLabel.setText("");
        bestLabel.setText("");
        idleFormula.setText("");
        emptyNote.setText("");
    }

    // a free task always goes to the free worker with the lowest number (see Simulator),
    // so the workers that get tasks are always Worker 1..used, and every row after that is empty.
    // used is also the most tasks that ever run at the same time
    private String emptyRowsText(ScheduleResult r) {
        // highest worker number that got a task (index + 1, since the index starts at 0)
        int used = 0;
        for (ScheduledSegment s : r.getSegments()) {
            used = Math.max(used, s.getWorkerIndex() + 1);
        }
        int workers = r.getWorkerCount();
        // every worker got at least one task, nothing to say
        if (used >= workers) {
            return "";
        }
        // one empty row: "Worker 5 gets", several: "Workers 4-100 get"
        String rows = (used + 1 == workers) ? "Worker " + workers + " gets" : "Workers " + (used + 1) + "-" + workers + " get";
        return rows + " no tasks (at most " + used + " tasks run at the same time)";
    }

    // show the whole chart when it is small, otherwise show MAX_VIEW_H and let the rest scroll
    // (+2 for the ScrollPane border, so a small chart doesn't get a scroll bar for 2 pixels)
    // min, pref and max are all set: with only pref the layout can still stretch it taller
    private void fitView(double chartHeight) {
        double h = Math.min(chartHeight, MAX_VIEW_H) + 2;
        chartScroll.setMinHeight(h);
        chartScroll.setPrefHeight(h);
        chartScroll.setMaxHeight(h);
        // setVvalue(0): scroll back to the top, so Worker 1 is visible after every redraw
        chartScroll.setVvalue(0);
    }

    // one line comparing every rule, e.g. "Input order: 65 min   |   Longest task first: 50 min   |   Longest task first saves 15 min"
    private String compareText(List<ScheduleResult> all) {
        // StringBuilder: build a long string piece by piece without making a new String each time
        StringBuilder sb = new StringBuilder();
        ScheduleResult best = all.get(0);
        // one loop does two jobs: write each rule's time, and find the fastest rule
        for (ScheduleResult r : all) {
            // put a separator before every rule except the first one
            if (sb.length() > 0) {
                sb.append("   |   ");
            }
            // append returns the same StringBuilder, so the calls can be chained
            sb.append(r.getStrategyName()).append(": ").append(r.getTotalTime()).append(" min");
            if (r.getTotalTime() < best.getTotalTime()) {
                best = r;
            }
        }
        // saved = slowest time - fastest time
        int saved = 0;
        for (ScheduleResult r : all) {
            saved = Math.max(saved, r.getTotalTime() - best.getTotalTime());
        }
        if (saved > 0) {
            sb.append("   |   ").append(best.getStrategyName()).append(" saves ").append(saved).append(" min");
        } else {
            // every rule finishes at the same time
            sb.append("   |   same result");
        }
        return sb.toString();
    }
}
