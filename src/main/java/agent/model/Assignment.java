package agent.model;

/**
 * Represents an academic or project assignment tracked by the KULAC AI Agent.
 * Each assignment stores a base estimated effort in hours and can be evaluated
 * against a student's productivity percentage to determine actual hours required.
 */
public class Assignment {

    private final String id;
    private final String course;
    private final String title;
    private final double estimatedHours;
    private final String dueDate;
    private boolean completed;

    /**
     * Creates a new Assignment instance with validation on required fields.
     *
     * @param id             Unique short identifier (e.g., "ASG-1").
     * @param course         Course code or subject (e.g., "COP1800C").
     * @param title          Human-readable task title.
     * @param estimatedHours Base estimated hours at 100% productivity (must be > 0).
     * @param dueDate        Target due date in ISO or readable string format.
     * @param completed      Whether the assignment has already been finished.
     */
    public Assignment(
            String id,
            String course,
            String title,
            double estimatedHours,
            String dueDate,
            boolean completed
    ) {
        if (id == null || id.isBlank()) {
            throw new IllegalArgumentException("Assignment id must not be blank.");
        }
        if (course == null || course.isBlank()) {
            throw new IllegalArgumentException("Course must not be blank.");
        }
        if (title == null || title.isBlank()) {
            throw new IllegalArgumentException("Assignment title must not be blank.");
        }
        if (Double.isNaN(estimatedHours) || Double.isInfinite(estimatedHours) || estimatedHours <= 0) {
            throw new IllegalArgumentException("Estimated task hours must be a finite number greater than 0.");
        }

        this.id = id.trim();
        this.course = course.trim();
        this.title = title.trim();
        this.estimatedHours = estimatedHours;
        this.dueDate = (dueDate == null || dueDate.isBlank()) ? "TBD" : dueDate.trim();
        this.completed = completed;
    }

    public String getId() {
        return id;
    }

    public String getCourse() {
        return course;
    }

    public String getTitle() {
        return title;
    }

    public double getEstimatedHours() {
        return estimatedHours;
    }

    public String getDueDate() {
        return dueDate;
    }

    public boolean isCompleted() {
        return completed;
    }

    public void setCompleted(boolean completed) {
        this.completed = completed;
    }
}
