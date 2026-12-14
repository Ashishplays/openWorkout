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

package com.health.openworkout.core.database;

import androidx.room.Dao;
import androidx.room.Delete;
import androidx.room.Insert;
import androidx.room.Query;

import com.health.openworkout.core.datatypes.WorkoutLog;

import java.util.List;

@Dao
public interface WorkoutLogDAO {
    @Insert
    long insert(WorkoutLog workoutLog);

    @Insert
    void insertAll(List<WorkoutLog> workoutLogs);

    @Delete
    void delete(WorkoutLog workoutLog);

    @Query("DELETE FROM WorkoutLog")
    void clear();

    @Query("SELECT * FROM WorkoutLog WHERE sessionName = :sessionName AND trainingPlanName = :planName ORDER BY finishedAt DESC LIMIT 1")
    WorkoutLog getLatest(String sessionName, String planName);

    @Query("SELECT * FROM WorkoutLog ORDER BY finishedAt DESC")
    List<WorkoutLog> getAll();
}
