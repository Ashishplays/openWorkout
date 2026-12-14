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

import android.text.format.DateUtils;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.recyclerview.widget.RecyclerView;

import com.health.openworkout.R;
import com.health.openworkout.core.datatypes.WorkoutLog;

import java.util.List;

public class HistoryAdapter extends RecyclerView.Adapter<HistoryAdapter.Holder> {
    public interface OnLongClick {
        void onLongClick(WorkoutLog log);
    }

    private final List<WorkoutLog> logs;
    private final OnLongClick onLongClick;

    public HistoryAdapter(List<WorkoutLog> logs, OnLongClick onLongClick) {
        this.logs = logs;
        this.onLongClick = onLongClick;
    }

    @NonNull
    @Override
    public Holder onCreateViewHolder(@NonNull ViewGroup parent, int viewType) {
        return new Holder(LayoutInflater.from(parent.getContext()).inflate(R.layout.item_history, parent, false));
    }

    @Override
    public void onBindViewHolder(@NonNull Holder h, int position) {
        WorkoutLog log = logs.get(position);
        h.title.setText(log.getSessionName());
        String when = DateUtils.formatDateTime(h.itemView.getContext(), log.getFinishedAt(),
                DateUtils.FORMAT_SHOW_DATE | DateUtils.FORMAT_SHOW_TIME | DateUtils.FORMAT_ABBREV_MONTH | DateUtils.FORMAT_SHOW_WEEKDAY | DateUtils.FORMAT_ABBREV_WEEKDAY);
        h.meta.setText(h.itemView.getContext().getString(R.string.history_item_meta,
                log.getTrainingPlanName(), log.getExerciseCount(), when));
        h.duration.setText(HistoryStats.formatDuration(log.getDurationSec()));
        h.itemView.setOnLongClickListener(v -> {
            onLongClick.onLongClick(log);
            return true;
        });
    }

    @Override
    public int getItemCount() {
        return logs.size();
    }

    static class Holder extends RecyclerView.ViewHolder {
        final TextView title, meta, duration;

        Holder(View v) {
            super(v);
            title = v.findViewById(R.id.historyTitle);
            meta = v.findViewById(R.id.historyMeta);
            duration = v.findViewById(R.id.historyDuration);
        }
    }
}
