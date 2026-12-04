package git.artdeell.nemesis.progresskeeper;

public class ProgressState {
    volatile int progress;
    volatile int resid;
    volatile Object[] varArg;
    /** Extra, UI defined information about the task (may be null). */
    volatile Object detail;
    /** Set when the user asked for this task to stop. */
    volatile boolean cancelled;

    public int getProgress() {
        return progress;
    }

    public int getResid() {
        return resid;
    }

    public Object[] getVarArg() {
        return varArg;
    }

    public Object getDetail() {
        return detail;
    }

    public boolean isCancelled() {
        return cancelled;
    }
}
