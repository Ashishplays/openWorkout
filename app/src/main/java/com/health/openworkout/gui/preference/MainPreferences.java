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

package com.health.openworkout.gui.preference;

import android.content.Intent;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.widget.Toast;
import android.util.Log;
import android.util.TypedValue;

import androidx.appcompat.app.AppCompatDelegate;
import androidx.core.content.ContextCompat;
import androidx.core.graphics.drawable.DrawableCompat;
import androidx.navigation.NavDirections;
import androidx.navigation.Navigation;
import androidx.activity.result.ActivityResultLauncher;
import androidx.activity.result.contract.ActivityResultContracts;
import androidx.preference.ListPreference;
import androidx.preference.Preference;
import androidx.preference.PreferenceManager;
import androidx.preference.PreferenceFragmentCompat;
import androidx.preference.PreferenceGroup;
import androidx.preference.SwitchPreferenceCompat;

import com.health.openworkout.BuildConfig;
import com.health.openworkout.R;
import com.health.openworkout.core.alarm.AlarmHandler;
import com.health.openworkout.core.utils.BackupUtils;
import com.google.android.material.dialog.MaterialAlertDialogBuilder;
import com.health.openworkout.gui.utils.FileDialogHelper;

import java.io.IOException;
import java.io.OutputStream;
import java.io.PrintWriter;
import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import timber.log.Timber;

public class MainPreferences extends PreferenceFragmentCompat {
    private FileDialogHelper fileDialogHelper;
    private final ExecutorService executor = Executors.newSingleThreadExecutor();

    private final ActivityResultLauncher<String> createBackupLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("application/zip"), uri -> {
                if (uri == null) return;
                runInBackground(() -> {
                    BackupUtils.Summary s = new BackupUtils(requireContext().getApplicationContext()).exportBackup(uri);
                    return getString(R.string.backup_done, s.toString());
                }, R.string.backup_failed, null);
            });

    private final ActivityResultLauncher<String> createCsvLauncher = registerForActivityResult(
            new ActivityResultContracts.CreateDocument("text/csv"), uri -> {
                if (uri == null) return;
                runInBackground(() -> getString(R.string.csv_done,
                        new BackupUtils(requireContext().getApplicationContext()).exportHistoryCsv(uri)),
                        R.string.backup_failed, null);
            });

    private final ActivityResultLauncher<String[]> openBackupLauncher = registerForActivityResult(
            new ActivityResultContracts.OpenDocument(), uri -> {
                if (uri == null) return;
                BackupUtils utils = new BackupUtils(requireContext().getApplicationContext());
                BackupUtils.Summary summary;
                try {
                    summary = utils.inspectBackup(uri);
                } catch (Exception ex) {
                    Timber.e(ex, "Backup check failed");
                    toast(getString(R.string.restore_failed, ex.getMessage()));
                    return;
                }
                new MaterialAlertDialogBuilder(requireContext())
                        .setTitle(R.string.restore_confirm_title)
                        .setMessage(getString(R.string.restore_confirm_msg, summary.toString()))
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.restore_action, (d, w) -> runInBackground(() -> {
                            BackupUtils.Summary s = utils.restoreBackup(uri);
                            new AlarmHandler().scheduleAlarms(requireContext().getApplicationContext());
                            return getString(R.string.restore_done, s.toString());
                        }, R.string.restore_failed, () -> {
                            String mode = PreferenceManager.getDefaultSharedPreferences(requireContext())
                                    .getString("themeMode", "system");
                            com.health.openworkout.core.Application.applyThemeMode(mode);
                            requireActivity().recreate();
                        }))
                        .show();
            });

    private interface Job {
        String run() throws Exception;
    }

    /** Runs file work off the main thread and reports the result in a toast. */
    private void runInBackground(Job job, int errorRes, Runnable onSuccess) {
        final android.content.Context appContext = requireContext().getApplicationContext();
        Toast.makeText(appContext, R.string.working, Toast.LENGTH_SHORT).show();
        executor.execute(() -> {
            String msg;
            boolean ok;
            try {
                msg = job.run();
                ok = true;
            } catch (Exception ex) {
                Timber.e(ex, "Data job failed");
                msg = appContext.getString(errorRes, ex.getMessage());
                ok = false;
            }
            final String finalMsg = msg;
            final boolean finalOk = ok;
            new Handler(Looper.getMainLooper()).post(() -> {
                Toast.makeText(appContext, finalMsg, Toast.LENGTH_LONG).show();
                if (finalOk && onSuccess != null && isAdded()) onSuccess.run();
            });
        });
    }

    private void toast(String msg) {
        Toast.makeText(requireContext(), msg, Toast.LENGTH_LONG).show();
    }

    @Override
    public void onCreatePreferences(Bundle savedInstanceState, String rootKey) {
        setPreferencesFromResource(R.xml.main_preferences, rootKey);

        TypedValue typedValue = new TypedValue();
        getContext().getTheme().resolveAttribute(R.attr.colorControlNormal, typedValue, true);
        int color = ContextCompat.getColor(getContext(), typedValue.resourceId);

        tintIcons(getPreferenceScreen(), color);

        fileDialogHelper = new FileDialogHelper(this);

        final ListPreference prefTheme = findPreference("themeMode");
        prefTheme.setOnPreferenceChangeListener((preference, newValue) -> {
            com.health.openworkout.core.Application.applyThemeMode((String) newValue);
            return true;
        });

        findPreference("backupAll").setOnPreferenceClickListener(p -> {
            createBackupLauncher.launch(BackupUtils.suggestedBackupName());
            return true;
        });
        findPreference("restoreAll").setOnPreferenceClickListener(p -> {
            openBackupLauncher.launch(new String[]{"application/zip", "application/x-zip-compressed", "application/octet-stream"});
            return true;
        });
        findPreference("exportCsv").setOnPreferenceClickListener(p -> {
            createCsvLauncher.launch(BackupUtils.suggestedCsvName());
            return true;
        });

        final Preference prefReminder = findPreference("reminder");
        prefReminder.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                NavDirections action = MainPreferencesDirections.actionMainPreferencesFragmentToReminderPreferencesFragment();
                Navigation.findNavController(getActivity(), R.id.nav_host_fragment).navigate(action);
                return true;
            }
        });

        final Preference prefSound= findPreference("sound");
        prefSound.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                NavDirections action = MainPreferencesDirections.actionMainPreferencesFragmentToSoundPreferencesFragment();
                Navigation.findNavController(getActivity(), R.id.nav_host_fragment).navigate(action);
                return true;
            }
        });

        final SwitchPreferenceCompat prefDebugLogging = findPreference("debugLogging");
        prefDebugLogging.setChecked(getEnabledFileDebugTree() != null);
        prefDebugLogging.setOnPreferenceChangeListener(new Preference.OnPreferenceChangeListener() {
            @Override
            public boolean onPreferenceChange(Preference preference, Object newValue) {
                if (!prefDebugLogging.isChecked()) {
                    DateFormat format = new SimpleDateFormat("yyyy-MM-dd_HH-mm");
                    String fileName = String.format("openWorkout_%s.txt", format.format(new Date()));

                    fileDialogHelper.openDebugFileDialog(fileName);
                } else {
                    FileDebugTree tree = getEnabledFileDebugTree();
                    if (tree != null) {
                        Timber.d("Debug log disabled");
                        Timber.uproot(tree);
                        tree.close();
                    }
                }

                return true;
            }
        });

        final Preference prefRemoveAd = findPreference("removeAd");
        prefRemoveAd.setOnPreferenceClickListener(new Preference.OnPreferenceClickListener() {
            @Override
            public boolean onPreferenceClick(Preference preference) {
                NavDirections action = MainPreferencesDirections.actionMainPreferencesFragmentToBillingFragment();
                Navigation.findNavController(getActivity(), R.id.nav_host_fragment).navigate(action);
                return true;
            }
        });

        if (BuildConfig.FLAVOR == "fdroid") {
            prefRemoveAd.setVisible(false);
        } else {
            prefRemoveAd.setVisible(true);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        fileDialogHelper.onRequestPermissionsResult(requestCode, permissions, grantResults);
    }

    @Override
    public void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (fileDialogHelper.onActivityResult(requestCode, resultCode, data)) {
            Uri uri = data.getData();

            startLogTo(uri);
        }
    }

    private void startLogTo(Uri uri) {
        try {
            OutputStream output = getActivity().getContentResolver().openOutputStream(uri);
            Timber.plant(new FileDebugTree(output));
            Timber.d("Debug log enabled, %s v%s (%d), SDK %d, %s %s",
                    getResources().getString(R.string.app_name),
                    BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE,
                    Build.VERSION.SDK_INT, Build.MANUFACTURER, Build.MODEL);
        }
        catch (IOException ex) {
            Timber.e(ex, "Failed to open debug log %s", uri.toString());
        }
    }

    private FileDebugTree getEnabledFileDebugTree() {
        for (Timber.Tree tree : Timber.forest()) {
            if (tree instanceof FileDebugTree) {
                return (FileDebugTree) tree;
            }
        }
        return null;
    }

    class FileDebugTree extends Timber.DebugTree {
        PrintWriter writer;
        DateFormat format;

        FileDebugTree(OutputStream output) {
            writer = new PrintWriter(output, true);
            format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS");
        }

        void close() {
            writer.close();
        }

        private String priorityToString(int priority) {
            switch (priority) {
                case Log.ASSERT:
                    return "Assert";
                case Log.ERROR:
                    return "Error";
                case Log.WARN:
                    return "Warning";
                case Log.INFO:
                    return "Info";
                case Log.DEBUG:
                    return "Debug";
                case Log.VERBOSE:
                    return "Verbose";
            }
            return String.format("Unknown (%d)", priority);
        }

        @Override
        protected synchronized void log(int priority, String tag, String message, Throwable t) {
            final long id = Thread.currentThread().getId();
            writer.printf("%s %s [%d] %s: %s\r\n",
                    format.format(new Date()), priorityToString(priority), id, tag, message);
        }
    }

    private static void tintIcons(Preference preference, int color) {
        if (preference instanceof PreferenceGroup) {
            PreferenceGroup group = ((PreferenceGroup) preference);
            for (int i = 0; i < group.getPreferenceCount(); i++) {
                tintIcons(group.getPreference(i), color);
            }
        } else {
            Drawable icon = preference.getIcon();
            if (icon != null) {
                DrawableCompat.setTint(icon, color);
            }
        }
    }
}
