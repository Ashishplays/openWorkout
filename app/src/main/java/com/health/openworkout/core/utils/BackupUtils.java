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

package com.health.openworkout.core.utils;

import android.content.Context;
import android.content.SharedPreferences;
import android.net.Uri;

import androidx.preference.PreferenceManager;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.database.AppDatabase;
import com.health.openworkout.core.datatypes.TrainingPlan;
import com.health.openworkout.core.datatypes.User;
import com.health.openworkout.core.datatypes.WorkoutItem;
import com.health.openworkout.core.datatypes.WorkoutLog;
import com.health.openworkout.core.datatypes.WorkoutSession;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.io.OutputStreamWriter;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

/**
 * Full backup and restore of everything the app stores: training plans with their
 * sessions and exercises, workout history, settings and user-added media files.
 * A backup is one .zip file with backup.json plus a files/ folder.
 */
public class BackupUtils {
    public static final int FORMAT_VERSION = 1;
    private static final String JSON_ENTRY = "backup.json";
    private static final String FILES_PREFIX = "files/";

    private final Context context;
    private final Gson gson = new GsonBuilder().setPrettyPrinting().create();

    public static class Summary {
        public int plans, sessions, exercises, logs, files;

        @Override
        public String toString() {
            return plans + " plans, " + sessions + " sessions, " + exercises + " exercises, " + logs + " logged workouts";
        }
    }

    public BackupUtils(Context context) {
        this.context = context;
    }

    public static String suggestedBackupName() {
        return "openWorkout-backup-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".zip";
    }

    public static String suggestedCsvName() {
        return "openWorkout-history-" + new SimpleDateFormat("yyyy-MM-dd", Locale.US).format(new Date()) + ".csv";
    }

    // ------------------------------------------------------------------ export

    public Summary exportBackup(Uri target) throws IOException {
        OpenWorkout ow = OpenWorkout.getInstance();
        Summary summary = new Summary();
        List<TrainingPlan> plans = ow.getTrainingPlans();
        List<WorkoutLog> logs = ow.getWorkoutLogs();

        JsonObject root = new JsonObject();
        root.addProperty("format", "openWorkoutPlusBackup");
        root.addProperty("version", FORMAT_VERSION);
        root.addProperty("exportedAt", System.currentTimeMillis());
        root.addProperty("filesDir", context.getFilesDir().getAbsolutePath());

        User user = ow.getCurrentUser();
        JsonObject userJson = new JsonObject();
        if (user != null) {
            userJson.addProperty("isMale", user.isMale());
            for (int i = 0; i < plans.size(); i++) {
                if (plans.get(i).getTrainingPlanId() == user.getTrainingsPlanId()) {
                    userJson.addProperty("selectedPlanIndex", i);
                }
            }
        }
        root.add("user", userJson);
        root.add("trainingPlans", gson.toJsonTree(plans));
        root.add("workoutLogs", gson.toJsonTree(logs));
        root.add("settings", settingsToJson());

        summary.plans = plans.size();
        for (TrainingPlan p : plans) {
            summary.sessions += p.getWorkoutSessions().size();
            for (WorkoutSession s : p.getWorkoutSessions()) summary.exercises += s.getWorkoutItems().size();
        }
        summary.logs = logs.size();

        OutputStream out = context.getContentResolver().openOutputStream(target, "wt");
        if (out == null) throw new IOException("Cannot open the chosen file for writing");
        try (ZipOutputStream zip = new ZipOutputStream(out)) {
            zip.putNextEntry(new ZipEntry(JSON_ENTRY));
            zip.write(gson.toJson(root).getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            summary.files = addFiles(zip, context.getFilesDir(), "");
        }
        return summary;
    }

    private int addFiles(ZipOutputStream zip, File dir, String rel) throws IOException {
        File[] children = dir.listFiles();
        if (children == null) return 0;
        int count = 0;
        byte[] buf = new byte[16384];
        for (File f : children) {
            String name = rel + f.getName();
            if (f.isDirectory()) {
                count += addFiles(zip, f, name + "/");
            } else if (f.isFile() && !f.getName().endsWith(".zip") && !f.getName().endsWith(".txt")) {
                zip.putNextEntry(new ZipEntry(FILES_PREFIX + name));
                try (InputStream in = new FileInputStream(f)) {
                    int n;
                    while ((n = in.read(buf)) > 0) zip.write(buf, 0, n);
                }
                zip.closeEntry();
                count++;
            }
        }
        return count;
    }

    private JsonObject settingsToJson() {
        SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        JsonObject out = new JsonObject();
        for (Map.Entry<String, ?> e : prefs.getAll().entrySet()) {
            Object v = e.getValue();
            JsonObject item = new JsonObject();
            if (v instanceof Boolean) { item.addProperty("t", "b"); item.addProperty("v", (Boolean) v); }
            else if (v instanceof Integer) { item.addProperty("t", "i"); item.addProperty("v", (Integer) v); }
            else if (v instanceof Long) { item.addProperty("t", "l"); item.addProperty("v", (Long) v); }
            else if (v instanceof Float) { item.addProperty("t", "f"); item.addProperty("v", (Float) v); }
            else if (v instanceof String) { item.addProperty("t", "s"); item.addProperty("v", (String) v); }
            else continue; // string sets are not used by the app
            out.add(e.getKey(), item);
        }
        return out;
    }

    // ------------------------------------------------------------------ import

    /** Reads and checks a backup without changing anything. */
    public Summary inspectBackup(Uri source) throws IOException {
        JsonObject root = readJson(source);
        Summary s = new Summary();
        JsonArray plans = root.getAsJsonArray("trainingPlans");
        s.plans = plans.size();
        for (JsonElement p : plans) {
            JsonArray sessions = p.getAsJsonObject().getAsJsonArray("workoutSessions");
            if (sessions == null) continue;
            s.sessions += sessions.size();
            for (JsonElement ws : sessions) {
                JsonArray items = ws.getAsJsonObject().getAsJsonArray("workoutItems");
                if (items != null) s.exercises += items.size();
            }
        }
        JsonArray logs = root.getAsJsonArray("workoutLogs");
        s.logs = logs == null ? 0 : logs.size();
        return s;
    }

    /** Replaces all app data with the backup's contents. */
    public Summary restoreBackup(Uri source) throws IOException {
        // Parse everything first, so a broken file changes nothing.
        JsonObject root = readJson(source);
        String oldFilesDir = root.has("filesDir") ? root.get("filesDir").getAsString() : null;
        String newFilesDir = context.getFilesDir().getAbsolutePath();

        List<TrainingPlan> plans = new ArrayList<>();
        for (JsonElement e : root.getAsJsonArray("trainingPlans")) {
            TrainingPlan plan = gson.fromJson(e, TrainingPlan.class);
            if (plan.getWorkoutSessions() == null) plan.setWorkoutSessions(new ArrayList<>());
            plan.setTrainingPlanId(0);
            plan.setImagePath(fixPath(plan.getImagePath(), oldFilesDir, newFilesDir));
            for (WorkoutSession s : plan.getWorkoutSessions()) {
                if (s.getWorkoutItems() == null) s.setWorkoutItems(new ArrayList<>());
                s.setWorkoutSessionId(0);
                for (WorkoutItem item : s.getWorkoutItems()) {
                    item.setWorkoutItemId(0);
                    item.setImagePath(fixPath(item.getImagePath(), oldFilesDir, newFilesDir));
                    item.setVideoPath(fixPath(item.getVideoPath(), oldFilesDir, newFilesDir));
                }
            }
            plans.add(plan);
        }
        List<WorkoutLog> logs = new ArrayList<>();
        JsonArray logArray = root.getAsJsonArray("workoutLogs");
        if (logArray != null) {
            for (JsonElement e : logArray) {
                WorkoutLog log = gson.fromJson(e, WorkoutLog.class);
                log.setWorkoutLogId(0);
                logs.add(log);
            }
        }
        if (plans.isEmpty()) throw new IOException("The backup contains no training plans");

        extractFiles(source);

        OpenWorkout ow = OpenWorkout.getInstance();
        AppDatabase db = ow.getAppDB();
        JsonObject userJson = root.has("user") ? root.getAsJsonObject("user") : new JsonObject();
        Summary summary = new Summary();
        db.runInTransaction(() -> {
            db.workoutItemDAO().clear();
            db.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM WorkoutSession");
            db.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM TrainingPlan");
            db.getOpenHelper().getWritableDatabase().execSQL("DELETE FROM User");
            db.workoutLogDAO().clear();

            List<Long> ids = new ArrayList<>();
            for (TrainingPlan p : plans) {
                ids.add(ow.insertTrainingPlan(p));
                summary.plans++;
                summary.sessions += p.getWorkoutSessions().size();
                for (WorkoutSession s : p.getWorkoutSessions()) summary.exercises += s.getWorkoutItems().size();
            }
            db.workoutLogDAO().insertAll(logs);
            summary.logs = logs.size();

            User user = new User();
            int idx = userJson.has("selectedPlanIndex") ? userJson.get("selectedPlanIndex").getAsInt() : 0;
            user.setTrainingsPlanId(ids.get(Math.max(0, Math.min(idx, ids.size() - 1))));
            if (userJson.has("isMale")) user.setMale(userJson.get("isMale").getAsBoolean());
            db.userDAO().insert(user);
        });
        ow.reloadUser();

        if (root.has("settings")) restoreSettings(root.getAsJsonObject("settings"));
        return summary;
    }

    private static String fixPath(String path, String oldDir, String newDir) {
        if (path == null || oldDir == null || oldDir.equals(newDir)) return path;
        return path.replace(oldDir, newDir);
    }

    private void restoreSettings(JsonObject settings) {
        SharedPreferences.Editor ed = PreferenceManager.getDefaultSharedPreferences(context).edit();
        for (Map.Entry<String, JsonElement> e : settings.entrySet()) {
            if (e.getKey().equals("debugLogging")) continue; // device-specific log file
            JsonObject item = e.getValue().getAsJsonObject();
            JsonPrimitive v = item.getAsJsonPrimitive("v");
            switch (item.get("t").getAsString()) {
                case "b": ed.putBoolean(e.getKey(), v.getAsBoolean()); break;
                case "i": ed.putInt(e.getKey(), v.getAsInt()); break;
                case "l": ed.putLong(e.getKey(), v.getAsLong()); break;
                case "f": ed.putFloat(e.getKey(), v.getAsFloat()); break;
                case "s": ed.putString(e.getKey(), v.getAsString()); break;
            }
        }
        ed.apply();
    }

    private JsonObject readJson(Uri source) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(source);
        if (in == null) throw new IOException("Cannot open the chosen file");
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (JSON_ENTRY.equals(entry.getName())) {
                    ByteArrayOutputStream bos = new ByteArrayOutputStream();
                    byte[] buf = new byte[16384];
                    int n;
                    while ((n = zip.read(buf)) > 0) bos.write(buf, 0, n);
                    JsonObject root;
                    try {
                        root = JsonParser.parseString(bos.toString("UTF-8")).getAsJsonObject();
                    } catch (RuntimeException ex) {
                        throw new IOException("The backup file is damaged", ex);
                    }
                    if (!root.has("format") || !"openWorkoutPlusBackup".equals(root.get("format").getAsString())
                            || !root.has("trainingPlans")) {
                        throw new IOException("This is not an openWorkout+ backup");
                    }
                    if (root.get("version").getAsInt() > FORMAT_VERSION) {
                        throw new IOException("This backup was made by a newer version of the app");
                    }
                    return root;
                }
            }
        }
        throw new IOException("This is not an openWorkout+ backup");
    }

    private void extractFiles(Uri source) throws IOException {
        File base = context.getFilesDir();
        String basePath = base.getCanonicalPath() + File.separator;
        InputStream in = context.getContentResolver().openInputStream(source);
        if (in == null) throw new IOException("Cannot open the chosen file");
        byte[] buf = new byte[16384];
        try (ZipInputStream zip = new ZipInputStream(in)) {
            ZipEntry entry;
            while ((entry = zip.getNextEntry()) != null) {
                if (entry.isDirectory() || !entry.getName().startsWith(FILES_PREFIX)) continue;
                File out = new File(base, entry.getName().substring(FILES_PREFIX.length()));
                if (!out.getCanonicalPath().startsWith(basePath)) continue; // no path escapes
                File parent = out.getParentFile();
                if (parent != null) parent.mkdirs();
                try (OutputStream os = new FileOutputStream(out)) {
                    int n;
                    while ((n = zip.read(buf)) > 0) os.write(buf, 0, n);
                }
            }
        }
    }

    // ------------------------------------------------------------------ CSV

    public int exportHistoryCsv(Uri target) throws IOException {
        List<WorkoutLog> logs = OpenWorkout.getInstance().getWorkoutLogs();
        SimpleDateFormat date = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
        SimpleDateFormat time = new SimpleDateFormat("HH:mm", Locale.US);
        OutputStream out = context.getContentResolver().openOutputStream(target, "wt");
        if (out == null) throw new IOException("Cannot open the chosen file for writing");
        try (Writer w = new OutputStreamWriter(out, StandardCharsets.UTF_8)) {
            w.write("date,time,training_plan,session,duration_seconds,duration_minutes,exercises\n");
            for (WorkoutLog l : logs) {
                Date d = new Date(l.getFinishedAt());
                w.write(date.format(d) + "," + time.format(d) + "," + csv(l.getTrainingPlanName()) + ","
                        + csv(l.getSessionName()) + "," + l.getDurationSec() + ","
                        + String.format(Locale.US, "%.1f", l.getDurationSec() / 60f) + "," + l.getExerciseCount() + "\n");
            }
        }
        return logs.size();
    }

    private static String csv(String s) {
        if (s == null) return "";
        if (s.contains(",") || s.contains("\"") || s.contains("\n")) return "\"" + s.replace("\"", "\"\"") + "\"";
        return s;
    }
}
