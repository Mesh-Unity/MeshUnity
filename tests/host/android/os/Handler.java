// SPDX-License-Identifier: GPL-3.0-only
package android.os;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Clock and delayed callbacks are driven explicitly by the JVM fixture. */
public final class Handler {
    private final List<Task> tasks = new ArrayList<>();
    private long now;

    public void post(Runnable action) { action.run(); }

    public void postDelayed(Runnable action, long delay) { tasks.add(new Task(action, now + delay)); }

    public void removeCallbacks(Runnable action) { tasks.removeIf(task -> task.action == action); }

    public void advanceBy(long millis) {
        long end = now + millis;
        while (true) {
            Task next = tasks.stream().min(Comparator.comparingLong(task -> task.at)).orElse(null);
            if (next == null || next.at > end) break;
            tasks.remove(next);
            now = next.at;
            next.action.run();
        }
        now = end;
    }

    private static final class Task {
        final Runnable action;
        final long at;

        Task(Runnable action, long at) { this.action = action; this.at = at; }
    }
}
