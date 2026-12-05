package taskweave.storage;

import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.charset.StandardCharsets;
import java.util.Scanner;

import taskweave.model.FixedTask;
import taskweave.model.PerUnitTask;
import taskweave.model.Task;
import taskweave.model.Workflow;

// file format, one task per line in input order:
//   FIXED|Chop|10|Wash
//   PER_UNIT|Dumplings|4,5|
// fields: type | name | minutes (or units,minutesPerUnit) | prerequisites separated by commas
// lines starting with # and empty lines are skipped
// saves a workflow to a text file and loads it back, both methods are static, so no object is needed
public class WorkflowFileIO {

    // write every task of w into file f, one line each
    // throws IOException: e.g. the folder can't be written to, the caller decides how to show the error
    public static void save(Workflow w, File f) throws IOException {
        // try-with-resources: the file is closed automatically at the end, even if an exception happens
        // UTF-8: so names with other languages (e.g. 炒飯) are saved and loaded back the same
        try (PrintWriter out = new PrintWriter(f, StandardCharsets.UTF_8)) {
            out.println("# TaskWeave workflow");   // header line, load() skips it because it starts with #
            // getTasks() is in input order, so the file keeps the same order
            // String.join(",", list): put the names together with commas, e.g. [Wash, Chop] -> "Wash,Chop" (empty list -> "")
            for (Task t : w.getTasks()) {
                out.println(t.getType() + "|" + t.getName() + "|" + durationText(t) + "|"
                        + String.join(",", t.getPrerequisites()));
            }
        }
    }

    // read file f and build a new Workflow from it
    // a wrong line throws IllegalArgumentException with its line number, a missing file throws IOException
    public static Workflow load(File f) throws IOException {
        Workflow w = new Workflow();
        // Scanner: reads the file line by line, also closed automatically by try-with-resources
        try (Scanner in = new Scanner(f, StandardCharsets.UTF_8)) {
            int lineNo = 0;   // counts every line, also skipped ones, so the number matches the line in the file
            // hasNextLine(): true while there is still a line left, nextLine(): read that line
            while (in.hasNextLine()) {
                String line = in.nextLine();
                lineNo++;
                // isBlank(): true if the line is empty or only spaces
                if (line.isBlank() || line.startsWith("#")) {
                    continue;   // skip this line, go to the next one
                }
                // this catch also covers addTask errors, e.g. the same task name on two lines
                try {
                    w.addTask(parseLine(line));
                } catch (IllegalArgumentException e) {
                    // add the line number to the message, so the user knows which line to fix
                    // e.g. "Line 2: duration is not a whole number: ten"
                    throw new IllegalArgumentException("Line " + lineNo + ": " + e.getMessage());
                }
            }
        }
        return w;
    }

    // the third field of a line: "10" for a fixed task, "4,5" (units,minutesPerUnit) for a per-unit task
    private static String durationText(Task t) {
        // instanceof: check the real class of t, only PerUnitTask has getUnits()
        if (t instanceof PerUnitTask) {
            PerUnitTask p = (PerUnitTask) t;   // cast: treat t as a PerUnitTask so its own getters can be called
            return p.getUnits() + "," + p.getMinutesPerUnit();
        }
        return String.valueOf(t.getDuration());   // String.valueOf: change int into String, e.g. 10 -> "10"
    }

    // turn one line of the file into a Task, e.g. "FIXED|Chop|10|Wash" -> Chop (10 min) waiting for Wash
    private static Task parseLine(String line) {
        // split("\\|"): | means "or" in a regex, so it needs \\ in front to mean a real | character
        // -1 keeps the last field even when it is empty
        // e.g. "FIXED|Wash|5|" -> ["FIXED", "Wash", "5", ""], without -1 the last "" is dropped and there are only 3 fields
        String[] parts = line.split("\\|", -1);
        // validation: every line must have exactly type | name | duration | prerequisites
        if (parts.length != 4) {
            throw new IllegalArgumentException("expected 4 fields separated by |, found " + parts.length);
        }
        String type = parts[0].trim();
        // trim the name too: a file edited by hand may have "FIXED| Wash |5|",
        // without trim the name would be " Wash " and "Chop|10|Wash" could not find it
        String name = parts[1].trim();
        String duration = parts[2].trim();

        // declared outside of try, so it can be used after the try catch block
        Task task;
        try {
            if (type.equals("FIXED")) {
                // parseInt: change String into int, e.g. "10" -> 10
                // the FixedTask constructor still checks the name and the minutes
                task = new FixedTask(name, Integer.parseInt(duration));
            } else if (type.equals("PER_UNIT")) {
                String[] nums = duration.split(",");   // e.g. "4,5" -> ["4", "5"]
                // validation: a per-unit task needs exactly two numbers
                if (nums.length != 2) {
                    throw new IllegalArgumentException("PER_UNIT needs units,minutesPerUnit");
                }
                task = new PerUnitTask(name, Integer.parseInt(nums[0].trim()), Integer.parseInt(nums[1].trim()));
            } else {
                // validation: only FIXED and PER_UNIT exist, e.g. "fixed" (lowercase) is also rejected
                throw new IllegalArgumentException("unknown task type " + type);
            }
        // only NumberFormatException is caught here, the other IllegalArgumentExceptions above
        // (e.g. "unknown task type") are not caught, so they go up to load() with their own message
        } catch (NumberFormatException e) {
            // parseInt throws this when the text isn't a whole number (e.g. "ten" or "2.5")
            throw new IllegalArgumentException("duration is not a whole number: " + duration);
        }

        // an empty last field means the task has no prerequisites
        if (!parts[3].isBlank()) {
            for (String p : parts[3].split(",")) {
                // trim each name, so "Wash, Chop" (space after the comma) still finds "Chop"
                String prerequisite = p.trim();
                // skip empty parts, e.g. "Wash,,Chop" or a comma at the end "Wash,"
                if (!prerequisite.isEmpty()) {
                    task.addPrerequisite(prerequisite);
                }
            }
        }
        return task;
    }
}
