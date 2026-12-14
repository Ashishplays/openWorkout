/*
 * Copyright (C) 2020 olie.xdev <olie.xdev@googlemail.com>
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

import androidx.room.Database;
import androidx.room.RoomDatabase;
import androidx.room.migration.Migration;
import androidx.sqlite.db.SupportSQLiteDatabase;

import com.health.openworkout.core.datatypes.TrainingPlan;
import com.health.openworkout.core.datatypes.User;
import com.health.openworkout.core.datatypes.WorkoutLog;
import com.health.openworkout.core.datatypes.WorkoutItem;
import com.health.openworkout.core.datatypes.WorkoutSession;

@Database(entities = {User.class, TrainingPlan.class, WorkoutSession.class, WorkoutItem.class, WorkoutLog.class}, version = 3)
public abstract class AppDatabase extends RoomDatabase {
    public abstract UserDAO userDAO();
    public abstract TrainingPlanDAO trainingPlanDAO();
    public abstract WorkoutSessionDAO workoutSessionDAO();
    public abstract WorkoutItemDAO workoutItemDAO();
    public abstract WorkoutLogDAO workoutLogDAO();

    public static final Migration MIGRATION_1_2 = new Migration(1, 2) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            database.beginTransaction();
            try {
                // Add isVideoMode
                database.execSQL("ALTER TABLE workoutItem ADD isVideoMode INTEGER NOT NULL default 1");

                database.setTransactionSuccessful();
            }
            finally {
                database.endTransaction();
            }
        }
    };

    public static final Migration MIGRATION_2_3 = new Migration(2, 3) {
        @Override
        public void migrate(SupportSQLiteDatabase database) {
            // Workout history table (openWorkout+)
            database.execSQL("CREATE TABLE IF NOT EXISTS `WorkoutLog` (`workoutLogId` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `finishedAt` INTEGER NOT NULL, `durationSec` INTEGER NOT NULL, `trainingPlanName` TEXT, `sessionName` TEXT, `exerciseCount` INTEGER NOT NULL)");
        }
    };
}
