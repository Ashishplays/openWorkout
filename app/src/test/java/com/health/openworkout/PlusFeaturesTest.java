/*
 * openWorkout+ tests: database upgrade, backup/restore round trip, history stats.
 * GPL-3.0-or-later, like the rest of openWorkout.
 */
package com.health.openworkout;

import static org.junit.Assert.*;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;

import androidx.preference.PreferenceManager;
import androidx.room.Room;
import androidx.room.testing.MigrationTestHelper;
import androidx.sqlite.db.SupportSQLiteDatabase;
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory;
import androidx.test.core.app.ApplicationProvider;
import androidx.test.platform.app.InstrumentationRegistry;

import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.database.AppDatabase;
import com.health.openworkout.core.datatypes.TrainingPlan;
import com.health.openworkout.core.datatypes.WorkoutLog;
import com.health.openworkout.core.datatypes.WorkoutSession;
import com.health.openworkout.core.utils.BackupUtils;
import com.health.openworkout.gui.history.HistoryStats;

import org.junit.Rule;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Calendar;
import java.util.List;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class PlusFeaturesTest {

    @Rule
    public MigrationTestHelper helper = new MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(), AppDatabase.class.getCanonicalName(),
            new FrameworkSQLiteOpenHelperFactory());

    @Test
    public void upgradeFromOriginalAppKeepsDataAndAddsHistory() throws Exception {
        SupportSQLiteDatabase db = helper.createDatabase("migrate.db", 2);
        db.execSQL("INSERT INTO TrainingPlan (trainingPlanId, orderNr, name, imagePath, isImagePathExternal, countFinishedTraining) VALUES (1, 0, 'My plan', 'x.png', 0, 3)");
        db.close();

        db = helper.runMigrationsAndValidate("migrate.db", 3, true, AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3);
        try (Cursor c = db.query("SELECT name FROM TrainingPlan")) {
            assertTrue(c.moveToFirst());
            assertEquals("My plan", c.getString(0));
        }
        try (Cursor c = db.query("SELECT COUNT(*) FROM WorkoutLog")) {
            assertTrue(c.moveToFirst());
            assertEquals(0, c.getInt(0));
        }
    }

    @Test
    public void backupThenRestoreBringsEverythingBack() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();

        List<TrainingPlan> plans = ow.getTrainingPlans();
        assertTrue("built-in plans exist", plans.size() >= 3);
        WorkoutSession session = plans.get(0).getWorkoutSessions().get(0);
        ow.logFinishedSession(session);
        ow.logFinishedSession(session);
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString("themeMode", "dark").commit();

        // a user media file that must travel with the backup
        File media = new File(context.getFilesDir(), "MyPlan/image/me.png");
        media.getParentFile().mkdirs();
        try (FileOutputStream o = new FileOutputStream(media)) { o.write(new byte[]{1, 2, 3}); }

        int planCount = plans.size();
        String firstPlanName = plans.get(0).getName();
        int exercisesInFirst = 0;
        for (WorkoutSession s : plans.get(0).getWorkoutSessions()) exercisesInFirst += s.getWorkoutItems().size();

        File backup = new File(context.getCacheDir(), "backup.zip");
        BackupUtils utils = new BackupUtils(context);
        BackupUtils.Summary exported = utils.exportBackup(Uri.fromFile(backup));
        assertEquals(planCount, exported.plans);
        assertEquals(2, exported.logs);
        assertTrue(backup.length() > 100);

        // wreck the current data
        ow.deleteTrainingPlan(plans.get(0));
        for (WorkoutLog l : ow.getWorkoutLogs()) ow.deleteWorkoutLog(l);
        media.delete();
        PreferenceManager.getDefaultSharedPreferences(context).edit().putString("themeMode", "light").commit();

        BackupUtils.Summary inspected = utils.inspectBackup(Uri.fromFile(backup));
        assertEquals(planCount, inspected.plans);

        BackupUtils.Summary restored = utils.restoreBackup(Uri.fromFile(backup));
        assertEquals(planCount, restored.plans);
        assertEquals(2, restored.logs);

        List<TrainingPlan> after = ow.getTrainingPlans();
        assertEquals(planCount, after.size());
        assertEquals(firstPlanName, after.get(0).getName());
        int exercisesAfter = 0;
        for (WorkoutSession s : after.get(0).getWorkoutSessions()) exercisesAfter += s.getWorkoutItems().size();
        assertEquals(exercisesInFirst, exercisesAfter);
        assertEquals(2, ow.getWorkoutLogs().size());
        assertEquals(session.getName(), ow.getWorkoutLogs().get(0).getSessionName());
        assertNotNull(ow.getCurrentUser());
        assertNotNull(ow.getTrainingPlan(ow.getCurrentUser().getTrainingsPlanId()));
        assertTrue("media restored", media.exists());
        assertArrayEquals(new byte[]{1, 2, 3}, Files.readAllBytes(media.toPath()));

        // CSV
        File csv = new File(context.getCacheDir(), "h.csv");
        assertEquals(2, utils.exportHistoryCsv(Uri.fromFile(csv)));
        List<String> lines = Files.readAllLines(csv.toPath());
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).startsWith("date,time,training_plan"));
    }

    @Test
    public void restoreRejectsAFileThatIsNotABackup() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        OpenWorkout.getInstance().initTrainingPlans();
        int before = OpenWorkout.getInstance().getTrainingPlans().size();
        File junk = new File(context.getCacheDir(), "junk.zip");
        Files.write(junk.toPath(), "hello".getBytes());
        try {
            new BackupUtils(context).restoreBackup(Uri.fromFile(junk));
            fail("should refuse");
        } catch (java.io.IOException expected) {
            assertTrue(expected.getMessage().contains("not an openWorkout+ backup"));
        }
        assertEquals("nothing deleted", before, OpenWorkout.getInstance().getTrainingPlans().size());
    }

    @Test
    public void streaksAndWeeksAreCounted() {
        Calendar now = Calendar.getInstance();
        now.set(2026, Calendar.DECEMBER, 10, 18, 0, 0); // a Thursday
        List<WorkoutLog> logs = new ArrayList<>();
        // today, yesterday, day before: 3-day current streak
        for (int d = 0; d < 3; d++) logs.add(log(now, -d, 600));
        // a separate 5-day run two weeks earlier
        for (int d = 14; d < 19; d++) logs.add(log(now, -d, 300));

        HistoryStats s = HistoryStats.compute(logs, now.getTimeInMillis());
        assertEquals(8, s.totalWorkouts);
        assertEquals(3 * 600 + 5 * 300, s.totalSec);
        assertEquals(3, s.currentStreak);
        assertEquals(5, s.bestStreak);
        float sum = 0;
        for (float m : s.weeklyMinutes) sum += m;
        assertEquals((3 * 600 + 5 * 300) / 60f, sum, 0.01);
        assertTrue(s.thisWeek >= 1);

        // streak still counts if today has no workout yet
        logs.remove(0);
        assertEquals(2, HistoryStats.compute(logs, now.getTimeInMillis()).currentStreak);
        assertEquals(0, HistoryStats.compute(new ArrayList<>(), now.getTimeInMillis()).currentStreak);
    }

    private static WorkoutLog log(Calendar base, int dayOffset, long sec) {
        Calendar c = (Calendar) base.clone();
        c.add(Calendar.DAY_OF_YEAR, dayOffset);
        c.set(Calendar.HOUR_OF_DAY, 7);
        WorkoutLog l = new WorkoutLog();
        l.setFinishedAt(c.getTimeInMillis());
        l.setDurationSec(sec);
        l.setSessionName("Day");
        l.setTrainingPlanName("Plan");
        l.setExerciseCount(5);
        return l;
    }

    @Test
    public void copiedSessionKeepsExercisesButIsIndependent() {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        TrainingPlan plan = ow.getTrainingPlans().get(1);
        List<WorkoutSession> sessions = plan.getWorkoutSessions();
        WorkoutSession last = sessions.get(sessions.size() - 1);
        last.getWorkoutItems().get(0).setRepetitionCount(17);
        last.getWorkoutItems().get(0).setFinished(true);
        ow.updateWorkoutItem(last.getWorkoutItems().get(0));

        WorkoutSession copy = ow.copyOfSession(ow.getWorkoutSession(last.getWorkoutSessionId()));
        copy.setName("Day 99");
        copy.setTrainingPlanId(plan.getTrainingPlanId());
        long newId = ow.insertWorkoutSession(copy);

        WorkoutSession stored = ow.getWorkoutSession(newId);
        WorkoutSession original = ow.getWorkoutSession(last.getWorkoutSessionId());
        assertEquals(original.getWorkoutItems().size(), stored.getWorkoutItems().size());
        assertEquals(17, stored.getWorkoutItems().get(0).getRepetitionCount());
        assertFalse("copy starts not done", stored.getWorkoutItems().get(0).isFinished());
        assertFalse(stored.isFinished());

        // changing the copy leaves the original alone
        stored.getWorkoutItems().get(0).setRepetitionCount(20);
        ow.updateWorkoutItem(stored.getWorkoutItems().get(0));
        assertEquals(17, ow.getWorkoutSession(last.getWorkoutSessionId()).getWorkoutItems().get(0).getRepetitionCount());
        assertNotEquals(original.getWorkoutItems().get(0).getWorkoutItemId(), stored.getWorkoutItems().get(0).getWorkoutItemId());
    }

    @Test
    public void undoReversesAFinishedSession() {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        WorkoutSession s = ow.getTrainingPlans().get(0).getWorkoutSessions().get(0);
        WorkoutSession other = ow.getTrainingPlans().get(0).getWorkoutSessions().get(1);
        ow.logFinishedSession(other);   // must survive the undo
        s.setFinished(true);
        ow.updateWorkoutSession(s);
        for (com.health.openworkout.core.datatypes.WorkoutItem i : s.getWorkoutItems()) { i.setFinished(true); ow.updateWorkoutItem(i); }
        ow.logFinishedSession(s);
        // other tests in this run may have left history behind, so count relative to now
        int before = ow.getWorkoutLogs().size();
        int otherBefore = countFor(ow, other.getName());
        int sBefore = countFor(ow, s.getName());

        ow.undoWorkoutSession(ow.getWorkoutSession(s.getWorkoutSessionId()));

        WorkoutSession after = ow.getWorkoutSession(s.getWorkoutSessionId());
        assertFalse(after.isFinished());
        for (com.health.openworkout.core.datatypes.WorkoutItem i : after.getWorkoutItems()) assertFalse(i.isFinished());
        assertEquals("exactly one entry removed", before - 1, ow.getWorkoutLogs().size());
        assertEquals("the undone session lost one entry", sBefore - 1, countFor(ow, s.getName()));
        assertEquals("other history untouched", otherBefore, countFor(ow, other.getName()));
    }

    private static int countFor(OpenWorkout ow, String sessionName) {
        int n = 0;
        for (WorkoutLog l : ow.getWorkoutLogs()) if (sessionName.equals(l.getSessionName())) n++;
        return n;
    }

    @Test
    public void pickedPhotoIsCopiedInAndSurvivesPlanExport() throws Exception {
        Context context = ApplicationProvider.getApplicationContext();
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();

        // a photo "picked" from somewhere outside the app
        File picked = new File(context.getCacheDir(), "IMG_2041.jpg");
        Files.write(picked.toPath(), new byte[]{9, 8, 7, 6});
        String stored = com.health.openworkout.gui.utils.MediaUtils.copyToAppStorage(context, Uri.fromFile(picked), "images");

        File copy = new File(Uri.parse(stored).getPath());
        assertTrue("copy lives in app storage", copy.getCanonicalPath().startsWith(context.getFilesDir().getCanonicalPath()));
        assertArrayEquals(new byte[]{9, 8, 7, 6}, Files.readAllBytes(copy.toPath()));
        picked.delete(); // the original going away must not matter
        assertTrue(copy.exists());

        TrainingPlan plan = ow.getTrainingPlans().get(0);
        plan.setImagePath(stored);
        plan.setImagePathExternal(true);
        ow.updateTrainingPlan(plan);

        File zip = new File(context.getCacheDir(), "plan.zip");
        new com.health.openworkout.core.utils.PackageUtils(context)
                .exportTrainingPlan(ow.getTrainingPlan(plan.getTrainingPlanId()), Uri.fromFile(zip));
        boolean found = false;
        try (java.util.zip.ZipInputStream z = new java.util.zip.ZipInputStream(new java.io.FileInputStream(zip))) {
            java.util.zip.ZipEntry e;
            while ((e = z.getNextEntry()) != null) {
                assertFalse("entry names must not start with /", e.getName().startsWith("/"));
                if (e.getName().endsWith(copy.getName())) found = true;
            }
        }
        assertTrue("exported plan contains the photo", found);
    }
}
