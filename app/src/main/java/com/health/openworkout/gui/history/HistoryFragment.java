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

import android.os.Bundle;
import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.recyclerview.widget.LinearLayoutManager;
import androidx.recyclerview.widget.RecyclerView;

import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.health.openworkout.R;
import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.datatypes.WorkoutLog;

import java.util.List;

public class HistoryFragment extends Fragment {
    private View root;

    @Override
    public View onCreateView(@NonNull LayoutInflater inflater, ViewGroup container, Bundle savedInstanceState) {
        root = inflater.inflate(R.layout.fragment_history, container, false);
        RecyclerView list = root.findViewById(R.id.historyList);
        list.setLayoutManager(new LinearLayoutManager(getContext()));
        list.setNestedScrollingEnabled(false);
        refresh();
        return root;
    }

    private void refresh() {
        List<WorkoutLog> logs = OpenWorkout.getInstance().getWorkoutLogs();
        HistoryStats s = HistoryStats.compute(logs, System.currentTimeMillis());

        setText(R.id.statWorkoutsValue, String.valueOf(s.totalWorkouts));
        setText(R.id.statWorkoutsSub, s.totalWorkouts > 0
                ? getString(R.string.stat_avg, HistoryStats.formatDuration(s.totalSec / s.totalWorkouts)) : "");
        setText(R.id.statTimeValue, HistoryStats.formatDuration(s.totalSec));
        setText(R.id.statTimeSub, s.totalWorkouts > 0
                ? getString(R.string.stat_longest, HistoryStats.formatDuration(s.longestSec)) : "");
        setText(R.id.statStreakValue, String.valueOf(s.currentStreak));
        setText(R.id.statStreakSub, getString(R.string.stat_best_streak, s.bestStreak));
        setText(R.id.statWeekValue, String.valueOf(s.thisWeek));
        setText(R.id.statWeekSub, getString(R.string.stat_last_week, s.lastWeek));

        ((WeeklyChartView) root.findViewById(R.id.weeklyChart)).setData(s.weeklyMinutes, s.weekStarts);

        RecyclerView list = root.findViewById(R.id.historyList);
        list.setAdapter(new HistoryAdapter(logs, this::confirmDelete));
        root.findViewById(R.id.historyEmpty).setVisibility(logs.isEmpty() ? View.VISIBLE : View.GONE);
    }

    private void confirmDelete(WorkoutLog log) {
        String when = DateUtils.formatDateTime(getContext(), log.getFinishedAt(),
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_ABBREV_MONTH);
        new MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.history_delete_title)
                .setMessage(getString(R.string.history_delete_msg, log.getSessionName(), when))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.label_delete, (d, w) -> {
                    OpenWorkout.getInstance().deleteWorkoutLog(log);
                    refresh();
                })
                .show();
    }

    private void setText(int id, String text) {
        TextView v = root.findViewById(id);
        v.setText(text);
        v.setVisibility(text.isEmpty() ? View.GONE : View.VISIBLE);
    }
}
