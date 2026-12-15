package com.health.openworkout;

import static org.junit.Assert.*;

import android.content.Context;
import android.net.Uri;

import androidx.test.core.app.ApplicationProvider;

import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.datatypes.TrainingPlan;
import com.health.openworkout.core.datatypes.WorkoutItem;
import com.health.openworkout.core.datatypes.WorkoutSession;
import com.health.openworkout.core.utils.PackageUtils;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.nio.file.Files;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public class ImportAndSeedTest {
    private static final File PKG = new File("../pkg");

    private Context context() {
        return ApplicationProvider.getApplicationContext();
    }

    private TrainingPlan importFile(File f) {
        return new PackageUtils(context()).importTrainingPlan(Uri.fromFile(f));
    }

    private void assertMediaExists(TrainingPlan plan) {
        if (plan.isImagePathExternal()) {
            assertTrue("plan image " + plan.getImagePath(), new File(Uri.parse(plan.getImagePath()).getPath()).isFile());
        }
        for (WorkoutSession s : plan.getWorkoutSessions()) {
            for (WorkoutItem i : s.getWorkoutItems()) {
                if (i.isImagePathExternal()) {
                    assertTrue("item image " + i.getImagePath(), new File(Uri.parse(i.getImagePath()).getPath()).isFile());
                }
                if (i.isVideoPathExternal()) {
                    assertTrue("item video " + i.getVideoPath(), new File(Uri.parse(i.getVideoPath()).getPath()).isFile());
                }
            }
        }
    }

    @Test
    public void deletedBuiltInPlansStayDeleted() {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        assertFalse(ow.getTrainingPlans().isEmpty());

        java.util.List<TrainingPlan> plans = ow.getTrainingPlans();
        for (TrainingPlan p : plans) {
            ow.deleteTrainingPlan(p);
        }
        try {
            ow.initTrainingPlans(); // what happens on every app start
            assertTrue("deleted plans must not come back", ow.getTrainingPlans().isEmpty());
            assertNotNull(ow.getCurrentUser());
        } finally {
            // other tests in this run share the database
            ow.insertTrainingPlan(new com.health.openworkout.core.training.SevenMinutesTraining());
            ow.insertTrainingPlan(new com.health.openworkout.core.training.BeginnersTraining());
            ow.insertTrainingPlan(new com.health.openworkout.core.training.AbdominalMuscleTraining());
        }
    }

    @Test
    public void samplePackagesImportWithTheirPictures() throws Exception {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        File[] zips = PKG.listFiles((d, n) -> n.endsWith(".zip"));
        assertNotNull(zips);
        assertTrue(zips.length >= 3);

        for (File zip : zips) {
            int before = ow.getTrainingPlans().size();
            File copy = new File(context().getCacheDir(), zip.getName());
            Files.copy(zip.toPath(), copy.toPath(), java.nio.file.StandardCopyOption.REPLACE_EXISTING);

            TrainingPlan imported = importFile(copy);
            assertNotNull("imports " + zip.getName(), imported);
            assertEquals(before + 1, ow.getTrainingPlans().size());

            TrainingPlan stored = ow.getTrainingPlan(imported.getTrainingPlanId());
            assertFalse(stored.getWorkoutSessions().isEmpty());
            assertFalse(stored.getWorkoutSessions().get(0).getWorkoutItems().isEmpty());
            assertMediaExists(stored);
            if (zip.getName().startsWith("Fatburner")) {
                assertTrue("uses the picture shipped in the zip", stored.isImagePathExternal());
                assertTrue(stored.getImagePath().contains("/files/imports/"));
            }
        }
    }

    @Test
    public void zipOfAFolderAndABareJsonBothImport() throws Exception {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        File source = new File(PKG, "Fatburner workout.zip");

        // what a phone's "compress" makes after the user extracted the export into a folder
        File rezipped = new File(context().getCacheDir(), "My folder.zip");
        File json = new File(context().getCacheDir(), "database.json");
        try (ZipInputStream in = new ZipInputStream(new FileInputStream(source));
             ZipOutputStream out = new ZipOutputStream(new FileOutputStream(rezipped))) {
            ZipEntry e;
            while ((e = in.getNextEntry()) != null) {
                String name = e.getName().replaceFirst("^/", "");
                byte[] data = in.readAllBytes();
                out.putNextEntry(new ZipEntry("Fatburner workout/" + name));
                out.write(data);
                out.closeEntry();
                if (name.equals("database.json")) {
                    Files.write(json.toPath(), data);
                }
            }
        }

        int before = ow.getTrainingPlans().size();
        TrainingPlan fromFolderZip = importFile(rezipped);
        assertNotNull(fromFolderZip);
        assertMediaExists(ow.getTrainingPlan(fromFolderZip.getTrainingPlanId()));

        TrainingPlan fromJson = importFile(json);
        assertNotNull("bare database.json imports", fromJson);
        assertEquals("Fatburner workout", fromJson.getName());
        // its own pictures were not in the json: falls back to built-in images, never a broken path
        assertMediaExists(ow.getTrainingPlan(fromJson.getTrainingPlanId()));
        assertEquals(before + 2, ow.getTrainingPlans().size());
    }

    @Test
    public void aFileThatIsNotAPlanIsRefusedCleanly() throws Exception {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        int before = ow.getTrainingPlans().size();

        File junk = new File(context().getCacheDir(), "notes.txt");
        Files.write(junk.toPath(), "hello, not a plan".getBytes());
        assertNull(importFile(junk));

        File emptyZip = new File(context().getCacheDir(), "empty.zip");
        try (ZipOutputStream out = new ZipOutputStream(new FileOutputStream(emptyZip))) {
            out.putNextEntry(new ZipEntry("readme.txt"));
            out.write("x".getBytes());
            out.closeEntry();
        }
        assertNull(importFile(emptyZip));
        assertEquals(before, ow.getTrainingPlans().size());
    }
}
