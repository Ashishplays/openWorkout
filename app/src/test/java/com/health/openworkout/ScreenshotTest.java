/* openWorkout+ : renders screens to PNG for a visual check (not a pass/fail test). GPL-3.0-or-later */
package com.health.openworkout;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.view.View;

import androidx.navigation.Navigation;
import androidx.preference.PreferenceManager;
import androidx.test.core.app.ApplicationProvider;

import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.datatypes.WorkoutLog;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import java.io.File;
import java.io.FileOutputStream;
import java.util.Calendar;

@RunWith(RobolectricTestRunner.class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = 34, qualifiers = "w411dp-h891dp-xxhdpi")
public class ScreenshotTest {
    private void seed() {
        OpenWorkout ow = OpenWorkout.getInstance();
        ow.initTrainingPlans();
        String[] names = {"Day 1 - Full body", "Day 2 - Core", "Day 3 - Legs", "7 minutes"};
        Calendar c = Calendar.getInstance();
        int[] dayOffsets = {0, 1, 2, 4, 5, 8, 9, 11, 15, 16, 18, 22, 25, 29, 33, 36, 43, 47, 50, 57, 64, 71};
        for (int i = 0; i < dayOffsets.length; i++) {
            Calendar d = (Calendar) c.clone();
            d.add(Calendar.DAY_OF_YEAR, -dayOffsets[i]);
            d.set(Calendar.HOUR_OF_DAY, 7);
            WorkoutLog l = new WorkoutLog();
            l.setFinishedAt(d.getTimeInMillis());
            l.setDurationSec(420 + (i * 137) % 900);
            l.setSessionName(names[i % names.length]);
            l.setTrainingPlanName(i % 4 == 3 ? "7 minutes workout" : "Beginners");
            l.setExerciseCount(6 + i % 5);
            ow.getAppDB().workoutLogDAO().insert(l);
        }
    }

    private void shoot(String mode, int dest, String file) throws Exception {
        PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
                .edit().putString("themeMode", mode).commit();
        com.health.openworkout.core.Application.applyThemeMode(mode);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        if (dest != 0) Navigation.findNavController(a, R.id.nav_host_fragment).navigate(dest);
        ShadowLooper.idleMainLooper();
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1233, 2673);
        Bitmap b = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File out = new File(System.getProperty("shotDir", "/tmp"), file);
        try (FileOutputStream o = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        ctl.pause().stop().destroy();
    }

    @Test
    public void screens() throws Exception {
        seed();
        shoot("light", 0, "home_light.png");
        shoot("light", R.id.nav_history, "history_light.png");
        shoot("dark", R.id.nav_history, "history_dark.png");
        shoot("light", R.id.nav_main_preferences, "settings_light.png");
    }
}
