/*
 * Copyright (C) 2026 openWorkout+ contributors (based on openWorkout by olie.xdev)
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <http://www.gnu.org/licenses/>
 */

package com.health.openworkout.gui.history;

import com.health.openworkout.core.datatypes.WorkoutLog;

import java.util.Calendar;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/** Figures shown at the top of the history screen, worked out from the log. */
public class HistoryStats {
    public static final int WEEKS = 12;

    public int totalWorkouts;
    public long totalSec;
    public long longestSec;
    public int currentStreak;
    public int bestStreak;
    public int thisWeek;
    public int lastWeek;
    /** Minutes per week, oldest first; the last entry is the current week. */
    public final float[] weeklyMinutes = new float[WEEKS];
    /** Start of each week (millis), oldest first. */
    public final long[] weekStarts = new long[WEEKS];

    public static HistoryStats compute(List<WorkoutLog> logs, long now) {
        HistoryStats s = new HistoryStats();
        s.totalWorkouts = logs.size();

        Calendar weekStart = Calendar.getInstance();
        weekStart.setTimeInMillis(now);
        weekStart.set(Calendar.HOUR_OF_DAY, 0);
        weekStart.set(Calendar.MINUTE, 0);
        weekStart.set(Calendar.SECOND, 0);
        weekStart.set(Calendar.MILLISECOND, 0);
        weekStart.set(Calendar.DAY_OF_WEEK, weekStart.getFirstDayOfWeek());
        if (weekStart.getTimeInMillis() > now) weekStart.add(Calendar.WEEK_OF_YEAR, -1);
        for (int i = WEEKS - 1; i >= 0; i--) {
            s.weekStarts[i] = weekStart.getTimeInMillis();
            weekStart.add(Calendar.WEEK_OF_YEAR, -1);
        }

        Set<Long> days = new HashSet<>();
        for (WorkoutLog l : logs) {
            s.totalSec += l.getDurationSec();
            s.longestSec = Math.max(s.longestSec, l.getDurationSec());
            days.add(dayKey(l.getFinishedAt()));
            for (int i = WEEKS - 1; i >= 0; i--) {
                if (l.getFinishedAt() >= s.weekStarts[i]) {
                    s.weeklyMinutes[i] += l.getDurationSec() / 60f;
                    if (i == WEEKS - 1) s.thisWeek++;
                    if (i == WEEKS - 2) s.lastWeek++;
                    break;
                }
            }
        }

        // Current streak: consecutive days ending today, or yesterday if today has none yet.
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(now);
        if (!days.contains(dayKey(c.getTimeInMillis()))) c.add(Calendar.DAY_OF_YEAR, -1);
        while (days.contains(dayKey(c.getTimeInMillis()))) {
            s.currentStreak++;
            c.add(Calendar.DAY_OF_YEAR, -1);
        }

        // Best streak over all logged days.
        for (Long d : days) {
            Calendar prev = fromKey(d);
            prev.add(Calendar.DAY_OF_YEAR, -1);
            if (days.contains(dayKey(prev.getTimeInMillis()))) continue; // not the start of a run
            int run = 0;
            Calendar k = fromKey(d);
            while (days.contains(dayKey(k.getTimeInMillis()))) {
                run++;
                k.add(Calendar.DAY_OF_YEAR, 1);
            }
            s.bestStreak = Math.max(s.bestStreak, run);
        }
        return s;
    }

    static long dayKey(long millis) {
        Calendar c = Calendar.getInstance();
        c.setTimeInMillis(millis);
        return c.get(Calendar.YEAR) * 1000L + c.get(Calendar.DAY_OF_YEAR);
    }

    private static Calendar fromKey(long key) {
        Calendar c = Calendar.getInstance();
        c.clear();
        c.set(Calendar.YEAR, (int) (key / 1000));
        c.set(Calendar.DAY_OF_YEAR, (int) (key % 1000));
        c.set(Calendar.HOUR_OF_DAY, 12);
        return c;
    }

    public static String formatDuration(long sec) {
        long h = sec / 3600, m = (sec % 3600) / 60;
        if (h > 0) return h + " h " + m + " min";
        if (m > 0) return m + " min";
        return sec + " s";
    }
}
