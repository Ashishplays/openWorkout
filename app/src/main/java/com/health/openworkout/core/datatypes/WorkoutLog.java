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

package com.health.openworkout.core.datatypes;

import androidx.annotation.Keep;
import androidx.room.ColumnInfo;
import androidx.room.Entity;
import androidx.room.PrimaryKey;

/**
 * One finished workout session, kept as history. Names are copied (not referenced)
 * so the history survives when a training plan is edited or deleted.
 */
@Keep
@Entity
public class WorkoutLog {
    @PrimaryKey(autoGenerate = true)
    private long workoutLogId;
    @ColumnInfo
    private long finishedAt; // epoch millis
    @ColumnInfo
    private long durationSec;
    @ColumnInfo
    private String trainingPlanName;
    @ColumnInfo
    private String sessionName;
    @ColumnInfo
    private int exerciseCount;

    public long getWorkoutLogId() { return workoutLogId; }
    public void setWorkoutLogId(long workoutLogId) { this.workoutLogId = workoutLogId; }
    public long getFinishedAt() { return finishedAt; }
    public void setFinishedAt(long finishedAt) { this.finishedAt = finishedAt; }
    public long getDurationSec() { return durationSec; }
    public void setDurationSec(long durationSec) { this.durationSec = durationSec; }
    public String getTrainingPlanName() { return trainingPlanName; }
    public void setTrainingPlanName(String trainingPlanName) { this.trainingPlanName = trainingPlanName; }
    public String getSessionName() { return sessionName; }
    public void setSessionName(String sessionName) { this.sessionName = sessionName; }
    public int getExerciseCount() { return exerciseCount; }
    public void setExerciseCount(int exerciseCount) { this.exerciseCount = exerciseCount; }
}
