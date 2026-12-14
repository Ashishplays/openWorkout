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
        shootArgs(mode, dest, null, file);
    }

    private void shootArgs(String mode, int dest, android.os.Bundle args, String file) throws Exception {
        PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
                .edit().putString("themeMode", mode).commit();
        com.health.openworkout.core.Application.applyThemeMode(mode);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        if (dest != 0) Navigation.findNavController(a, R.id.nav_host_fragment).navigate(dest, args);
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

    /** Draws the launcher icon as a phone would show it (rounded tile) and the in-app logo. */
    private void renderIcons() throws Exception {
        android.content.Context c = ApplicationProvider.getApplicationContext();
        int size = 432;
        Bitmap b = Bitmap.createBitmap(size * 3, size, Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(b);
        canvas.drawColor(0xFFECEFF1);
        // adaptive icon: layers are 108dp, the visible part is the middle 72dp
        canvas.save();
        android.graphics.Path clip = new android.graphics.Path();
        clip.addRoundRect(24, 24, size - 24, size - 24, 110, 110, android.graphics.Path.Direction.CW);
        canvas.clipPath(clip);
        int pad = (int) ((size - 48) * 18f / 72f);
        for (int id : new int[]{R.drawable.ic_launcher_background, R.drawable.ic_launcher_foreground}) {
            android.graphics.drawable.Drawable d = androidx.core.content.ContextCompat.getDrawable(c, id);
            d.setBounds(24 - pad, 24 - pad, size - 24 + pad, size - 24 + pad);
            d.draw(canvas);
        }
        canvas.restore();
        android.graphics.drawable.Drawable logo = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_logo_plus);
        logo.setBounds(size + 24, 24, 2 * size - 24, size - 24);
        logo.draw(canvas);
        android.graphics.drawable.Drawable mono = androidx.core.content.ContextCompat.getDrawable(c, R.drawable.ic_launcher_monochrome);
        mono.setTint(0xFF37474F);
        mono.setBounds(2 * size + 24 - pad, 24 - pad, 3 * size - 24 + pad, size - 24 + pad);
        mono.draw(canvas);
        File out = new File(System.getProperty("shotDir", "/tmp"), "icons.png");
        try (FileOutputStream o = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
    }

    @Test
    public void screens() throws Exception {
        seed();
        shoot("light", 0, "home_light.png");
        shoot("dark", 0, "home_dark.png");
        renderIcons();
        shoot("light", R.id.nav_history, "history_light.png");
        shoot("dark", R.id.nav_history, "history_dark.png");
        shoot("light", R.id.nav_main_preferences, "settings_light.png");
        com.health.openworkout.core.datatypes.WorkoutSession ws = OpenWorkout.getInstance().getTrainingPlans().get(0).getWorkoutSessions().get(0);
        android.os.Bundle b = new android.os.Bundle();
        b.putLong("SessionWorkoutId", ws.getWorkoutSessionId());
        shootArgs("light", R.id.nav_trophy, b, "trophy_light.png");
        android.os.Bundle sb = new android.os.Bundle();
        sb.putLong("TrainingPlanId", OpenWorkout.getInstance().getTrainingPlans().get(0).getTrainingPlanId());
        ws.setFinished(true);
        OpenWorkout.getInstance().updateWorkoutSession(ws);
        shootArgs("light", R.id.nav_sessions, sb, "sessions_light.png");
        shootArgs("light", R.id.nav_trainings, null, "trainings_light.png");
        android.os.Bundle wb = new android.os.Bundle();
        wb.putLong("SessionWorkoutId", ws.getWorkoutSessionId());
        shootArgs("light", R.id.nav_workout, wb, "workouts_light.png");
        android.os.Bundle eb = new android.os.Bundle();
        eb.putLong("WorkoutItemId", ws.getWorkoutItems().get(0).getWorkoutItemId());
        eb.putSerializable("Mode", com.health.openworkout.gui.datatypes.GenericSettingsFragment.SETTING_MODE.EDIT);
        shootArgs("light", R.id.nav_workoutsettings, eb, "workoutsettings_light.png");
        android.os.Bundle sl = new android.os.Bundle();
        sl.putLong("SessionWorkoutId", OpenWorkout.getInstance().getTrainingPlans().get(0).getWorkoutSessions().get(1).getWorkoutSessionId());
        shootArgs("light", R.id.nav_workoutslide, sl, "slide_light.png");
        shootArgs("dark", R.id.nav_workoutslide, sl, "slide_dark.png");
        shootDrawer("light", "drawer_light.png");
        shootMenu("light", "trainings_menu_light.png");
    }

    private void shootMenu(String mode, String file) throws Exception {
        com.health.openworkout.core.Application.applyThemeMode(mode);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        Navigation.findNavController(a, R.id.nav_host_fragment).navigate(R.id.nav_trainings);
        ShadowLooper.idleMainLooper();
        a.findViewById(R.id.expandableButton).performClick();
        ShadowLooper.idleMainLooper();
        org.robolectric.shadows.ShadowLooper.idleMainLooper(2, java.util.concurrent.TimeUnit.SECONDS);
        View root = a.getWindow().getDecorView();
        root.measure(View.MeasureSpec.makeMeasureSpec(1233, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(2673, View.MeasureSpec.EXACTLY));
        root.layout(0, 0, 1233, 2673);
        Bitmap b = Bitmap.createBitmap(1233, 2673, Bitmap.Config.ARGB_8888);
        root.draw(new Canvas(b));
        File out = new File(System.getProperty("shotDir", "/tmp"), file);
        try (FileOutputStream o = new FileOutputStream(out)) { b.compress(Bitmap.CompressFormat.PNG, 100, o); }
        ctl.pause().stop().destroy();
    }

    private void shootDrawer(String mode, String file) throws Exception {
        PreferenceManager.getDefaultSharedPreferences(ApplicationProvider.getApplicationContext())
                .edit().putString("themeMode", mode).commit();
        com.health.openworkout.core.Application.applyThemeMode(mode);
        ActivityController<MainActivity> ctl = Robolectric.buildActivity(MainActivity.class).setup();
        MainActivity a = ctl.get();
        androidx.drawerlayout.widget.DrawerLayout d = a.findViewById(R.id.drawer_layout);
        d.openDrawer(androidx.core.view.GravityCompat.START, false);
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
}
