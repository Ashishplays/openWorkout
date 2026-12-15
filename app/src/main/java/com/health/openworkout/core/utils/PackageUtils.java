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

package com.health.openworkout.core.utils;

import android.content.Context;
import android.database.Cursor;
import android.net.Uri;
import android.os.AsyncTask;
import android.provider.MediaStore;
import android.widget.Toast;

import com.google.gson.Gson;
import com.health.openworkout.R;
import com.health.openworkout.core.OpenWorkout;
import com.health.openworkout.core.datatypes.GitHubFile;
import com.health.openworkout.core.datatypes.TrainingPlan;
import com.health.openworkout.core.datatypes.WorkoutItem;
import com.health.openworkout.core.datatypes.WorkoutSession;

import java.io.BufferedInputStream;
import java.io.BufferedOutputStream;
import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;

import okhttp3.ResponseBody;
import retrofit2.Call;
import retrofit2.Callback;
import retrofit2.Response;
import retrofit2.Retrofit;
import retrofit2.converter.gson.GsonConverterFactory;
import retrofit2.http.GET;
import retrofit2.http.Streaming;
import retrofit2.http.Url;
import timber.log.Timber;

public class PackageUtils {
    private Context context;
    private Gson gson;
    private File trainingDir;
    private File trainingImageDir;
    private File trainingVideoDir;
    private Retrofit retrofit;
    private GitHubApi gitHubApi;
    private OnGitHubCallbackListener onGitHubCallbackListener;

    public PackageUtils(Context context) {
        this.context = context;
        gson = new Gson();

        retrofit = new Retrofit.Builder()
                .baseUrl("https://api.github.com/")
                .addConverterFactory(GsonConverterFactory.create())
                .build();

        gitHubApi = retrofit.create(GitHubApi.class);
    }

    public TrainingPlan importTrainingPlan(File zipFile) {
        String displayName = getDisplayName(zipFile);

        return importTrainingPlan(Uri.fromFile(zipFile), displayName);
    }

    public TrainingPlan importTrainingPlan(Uri zipFileUri) {
        String displayName = getDisplayName(zipFileUri);

        return importTrainingPlan(zipFileUri, displayName);
    }

    private TrainingPlan importTrainingPlan(Uri fileUri, String filename) {
        Timber.d("Import training plan " + filename);

        File importDir = new File(context.getFilesDir(), "imports/" + System.currentTimeMillis());

        try {
            importDir.mkdirs();
            File database = unpackImport(fileUri, importDir);
            TrainingPlan plan = readTrainingPlan(database, filename);
            File baseDir = database.getParentFile();

            plan.setTrainingPlanId(0);
            if (plan.isImagePathExternal()) {
                String found = findImportedMedia(plan.getImagePath(), baseDir);
                if (found != null) {
                    plan.setImagePath(found);
                } else {
                    plan.setImagePathExternal(false);
                    plan.setImagePath("defaultTraining.png");
                }
            }

            for (WorkoutSession session : plan.getWorkoutSessions()) {
                session.setWorkoutSessionId(0);
                if (session.getWorkoutItems() == null) {
                    continue;
                }
                for (WorkoutItem item : session.getWorkoutItems()) {
                    item.setWorkoutItemId(0);
                    if (item.isImagePathExternal()) {
                        String found = findImportedMedia(item.getImagePath(), baseDir);
                        if (found != null) {
                            item.setImagePath(found);
                        } else {
                            item.setImagePathExternal(false);
                            item.setImagePath("idle.png");
                        }
                    }
                    if (item.isVideoPathExternal()) {
                        String found = findImportedMedia(item.getVideoPath(), baseDir);
                        if (found != null) {
                            item.setVideoPath(found);
                        } else {
                            item.setVideoPathExternal(false);
                            item.setVideoPath("idle.mp4");
                        }
                    }
                }
            }

            plan.setTrainingPlanId(OpenWorkout.getInstance().insertTrainingPlan(plan));
            Timber.d("Imported training plan " + plan.getName());

            Toast.makeText(context, String.format(context.getString(R.string.label_info_imported), plan.getName(), filename), Toast.LENGTH_LONG).show();

            return plan;
        } catch (Exception ex) {
            deleteDirectory(importDir);
            String reason = ex.getMessage() != null ? ex.getMessage() : ex.getClass().getSimpleName();
            Toast.makeText(context, String.format(context.getString(R.string.error_import_failed), filename, reason), Toast.LENGTH_LONG).show();
            Timber.e(ex);
        }

        return null;
    }

    /** Copies a picked .zip or .json into importDir and returns the database.json to read. */
    private File unpackImport(Uri fileUri, File importDir) throws IOException {
        InputStream raw = context.getContentResolver().openInputStream(fileUri);
        if (raw == null) {
            throw new IOException(context.getString(R.string.error_import_unreadable));
        }

        BufferedInputStream in = new BufferedInputStream(raw);
        try {
            in.mark(4);
            byte[] magic = new byte[4];
            int n = in.read(magic);
            in.reset();

            boolean isZip = n == 4 && magic[0] == 'P' && magic[1] == 'K' && magic[2] == 3 && magic[3] == 4;

            if (!isZip) {
                File database = new File(importDir, "database.json");
                OutputStream out = new FileOutputStream(database);
                byte[] buf = new byte[8192];
                int r;
                while ((r = in.read(buf)) != -1) {
                    out.write(buf, 0, r);
                }
                out.close();
                return database;
            }

            String rootPath = importDir.getCanonicalPath() + File.separator;
            // Every plan exported by openWorkout names its entries "/database.json", "/image/...".
            // Android 14+ rejects such names in getNextEntry() ("Invalid zip entry path").
            // Turn that system check off; the canonical-path check below does the same job safely.
            if (android.os.Build.VERSION.SDK_INT >= 34) {
                dalvik.system.ZipPathValidator.clearCallback();
            }
            ZipInputStream zipIn = new ZipInputStream(in);
            ZipEntry entry;
            while ((entry = zipIn.getNextEntry()) != null) {
                String name = entry.getName().replace('\\', '/');
                while (name.startsWith("/")) {
                    name = name.substring(1);
                }
                if (name.isEmpty() || name.startsWith("__MACOSX")) {
                    continue;
                }
                File out = new File(importDir, name);
                if (!out.getCanonicalPath().startsWith(rootPath)) {
                    continue; // never write outside the import folder
                }
                if (entry.isDirectory()) {
                    out.mkdirs();
                } else {
                    out.getParentFile().mkdirs();
                    extractFile(zipIn, out);
                }
                zipIn.closeEntry();
            }
            zipIn.close();
        } finally {
            in.close();
        }

        File database = findDatabaseJson(importDir);
        if (database == null) {
            throw new IOException(context.getString(R.string.error_import_no_plan));
        }
        return database;
    }

    /** database.json anywhere in the package (zips of a folder put it one level down); else the only .json file. */
    private File findDatabaseJson(File dir) {
        java.util.ArrayDeque<File> queue = new java.util.ArrayDeque<>();
        queue.add(dir);
        File anyJson = null;
        while (!queue.isEmpty()) {
            File current = queue.poll();
            File[] children = current.listFiles();
            if (children == null) {
                continue;
            }
            java.util.Arrays.sort(children);
            for (File child : children) {
                if (child.isDirectory()) {
                    queue.add(child);
                } else if (child.getName().equalsIgnoreCase("database.json")) {
                    return child;
                } else if (anyJson == null && child.getName().toLowerCase().endsWith(".json")) {
                    anyJson = child;
                }
            }
        }
        return anyJson;
    }

    private TrainingPlan readTrainingPlan(File database, String filename) throws IOException {
        StringBuilder result = new StringBuilder();
        BufferedReader reader = new BufferedReader(new InputStreamReader(new FileInputStream(database), "UTF-8"));
        String line;
        while ((line = reader.readLine()) != null) {
            result.append(line).append('\n');
        }
        reader.close();

        String json = result.toString().trim();
        if (json.startsWith("\uFEFF")) {
            json = json.substring(1);
        }

        TrainingPlan plan;
        try {
            plan = gson.fromJson(json, TrainingPlan.class);
        } catch (RuntimeException ex) {
            throw new IOException(context.getString(R.string.error_import_no_plan));
        }

        if (plan == null || plan.getWorkoutSessions() == null) {
            throw new IOException(context.getString(R.string.error_import_no_plan));
        }
        if (plan.getName() == null || plan.getName().trim().isEmpty()) {
            plan.setName(filename);
        }
        return plan;
    }

    /**
     * Exported plans store media as absolute file:// paths of the phone that exported them
     * (often another app's folder). Find the same file inside the unpacked package instead.
     */
    private String findImportedMedia(String path, File baseDir) {
        if (path == null || path.isEmpty()) {
            return null;
        }
        String fileName = Uri.parse(path).getLastPathSegment();
        if (fileName == null) {
            fileName = new File(path).getName();
        }

        File[] candidates = {
                new File(baseDir, "image/" + fileName),
                new File(baseDir, "video/" + fileName),
                new File(baseDir, fileName)
        };
        for (File candidate : candidates) {
            if (candidate.isFile()) {
                return Uri.fromFile(candidate).toString();
            }
        }

        Uri uri = Uri.parse(path);
        if ("file".equals(uri.getScheme()) && uri.getPath() != null && new File(uri.getPath()).isFile()) {
            return path; // already on this phone
        }
        return null;
    }

    public void exportTrainingPlan(TrainingPlan trainingPlan, Uri zipFileUri) {
        Timber.d("Export training plan " + trainingPlan.getName());

        try {
            String zipFileDisplayName = getDisplayName(zipFileUri);

            trainingDir = new File(context.getFilesDir(), trainingPlan.getName());
            trainingImageDir = new File(context.getFilesDir(), trainingPlan.getName()+"/image");
            trainingVideoDir = new File(context.getFilesDir(), trainingPlan.getName()+ "/video");

            if (trainingDir.exists()) {
                deleteDirectory(trainingDir);
            }

            trainingDir.mkdir();
            trainingImageDir.mkdir();
            trainingVideoDir.mkdir();

            trainingPlan.setTrainingPlanId(0);

            if (trainingPlan.isImagePathExternal()) {
                trainingPlan.setImagePath(copyImageToInternalStorage(trainingPlan.getImagePath()));
            }

            for (WorkoutSession workoutSession : trainingPlan.getWorkoutSessions()) {
                workoutSession.setWorkoutSessionId(0);

                for (WorkoutItem workoutItem : workoutSession.getWorkoutItems()) {
                    workoutItem.setWorkoutItemId(0);

                   if (workoutItem.isImagePathExternal()) {
                       workoutItem.setImagePath(copyImageToInternalStorage(workoutItem.getImagePath()));
                   }

                   if (workoutItem.isVideoPathExternal()) {
                       workoutItem.setVideoPath(copyVideoToInternalStorage(workoutItem.getVideoPath()));
                   }
                }
            }

            String jsonString = gson.toJson(trainingPlan);
            File trainingDatabase = new File(trainingDir, "database.json");
            FileOutputStream jsonOut = new FileOutputStream(trainingDatabase);
            jsonOut.write(jsonString.getBytes());
            jsonOut.close();
            Timber.d("Written database.json");

            zipDirectory(trainingDir, zipFileUri);
            Timber.d("Zipped " + trainingPlan.getName());
            deleteDirectory(trainingDir);
            Toast.makeText(context, String.format(context.getString(R.string.label_info_exported), trainingPlan.getName(), zipFileDisplayName), Toast.LENGTH_LONG).show();
        }catch (IOException ex) {
            Toast.makeText(context, ex.getLocalizedMessage(), Toast.LENGTH_LONG).show();

            Timber.e(ex);
        }
    }

    private String copyImageToInternalStorage(String imagePath) throws IOException {
        Uri fileUri = Uri.parse(imagePath);
        String displayName = getDisplayName(fileUri);
        File trainingImg = new File(trainingImageDir, displayName);

        if (!trainingImg.exists()) {
            InputStream in = context.getContentResolver().openInputStream(fileUri);
            FileOutputStream out = new FileOutputStream(trainingImg);

            copyFile(in, out);

            Timber.d("Copied file " + displayName + " to internal storage");
        }

        return Uri.fromFile(trainingImg).toString();
    }

    private String copyVideoToInternalStorage(String videoPath) throws IOException {
        Uri fileUri = Uri.parse(videoPath);
        String displayName = getDisplayName(fileUri);
        File trainingVideo = new File(trainingVideoDir, displayName);

        if (!trainingVideo.exists()) {
            InputStream in = context.getContentResolver().openInputStream(fileUri);
            FileOutputStream out = new FileOutputStream(trainingVideo);

            copyFile(in, out);

            Timber.d("Copied file " + displayName + " to internal storage");
        }

        return Uri.fromFile(trainingVideo).toString();
    }

    private void copyFile(InputStream in, OutputStream out) throws IOException {
        byte[] buffer = new byte[1024];
        int read;
        while ((read = in.read(buffer)) != -1) {
            out.write(buffer, 0, read);
        }

        in.close();
        out.flush();
        out.close();
    }

    private String getDisplayName(File file) {
        String displayName = file.getName();

        String lower = displayName.toLowerCase();
        if (lower.endsWith(".zip") || lower.endsWith(".json")) {
            displayName = displayName.substring(0, displayName.lastIndexOf('.'));
        }

        return displayName;
    }

    private String getDisplayName(Uri uri) {
        String displayName = new String();
        String[] projection = {MediaStore.MediaColumns.DISPLAY_NAME};

        Cursor metaCursor = context.getContentResolver().query(uri, projection, null, null, null);
        if (metaCursor != null) {
            try {
                if (metaCursor.moveToFirst()) {
                    displayName = metaCursor.getString(0);
                }
            } finally {
                metaCursor.close();
            }
        }

        // file:// uris (media copied into app storage) have no content provider to ask
        if (displayName.isEmpty() && uri.getLastPathSegment() != null) {
            displayName = uri.getLastPathSegment();
        }

        String lower = displayName.toLowerCase();
        if (lower.endsWith(".zip") || lower.endsWith(".json")) {
            displayName = displayName.substring(0, displayName.lastIndexOf('.'));
        }

        return displayName;
    }

    private void zipDirectory(File directoryToCompress, Uri outputFile) throws IOException {
        OutputStream dest = context.getContentResolver().openOutputStream(outputFile);
        ZipOutputStream zipOutputStream = new ZipOutputStream(dest);

        compressDirectory(directoryToCompress, directoryToCompress, zipOutputStream);
        zipOutputStream.close();
    }

    private void compressDirectory(File rootDirectory, File currentDirectory, ZipOutputStream out) throws IOException {
        byte[] data = new byte[2048];

        File[] files = currentDirectory.listFiles();

        if (files != null) {
            for (File file : files) {
                if (file.isDirectory()) {
                    compressDirectory(rootDirectory, file, out);
                } else {
                    FileInputStream fi = new FileInputStream(file);
                    // creating structure and avoiding duplicate file names
                    String name = file.getAbsolutePath().replace(rootDirectory.getAbsolutePath(), "");
                    // no leading "/": Android 14+ refuses to unzip entries that start with one
                    while (name.startsWith("/")) {
                        name = name.substring(1);
                    }

                    ZipEntry entry = new ZipEntry(name);
                    out.putNextEntry(entry);
                    int count;
                    BufferedInputStream origin = new BufferedInputStream(fi, 2048);
                    while ((count = origin.read(data, 0, 2048)) != -1) {
                        out.write(data, 0, count);
                    }
                    origin.close();
                }
            }
        }
    }

    private void unzipFile(Uri zipFileUri, String filename) throws IOException {
        InputStream in = context.getContentResolver().openInputStream(zipFileUri);
        ZipInputStream zipIn = new ZipInputStream(in);

        File rootDir = new File(context.getFilesDir(),  filename);
        rootDir.mkdir();

        ZipEntry entry = zipIn.getNextEntry();
        // iterates over entries in the zip file
        while (entry != null) {
            File zipOut = new File(context.getFilesDir(),  filename + "/" + entry.getName());

            if (!entry.isDirectory()) {
                zipOut.getParentFile().mkdir();
                // if the entry is a file, extracts it
                extractFile(zipIn, zipOut);
                Timber.d("Extract file " + entry.getName());
            } else {
                zipOut.mkdir();
                Timber.d("Extract folder " + entry.getName());
            }
            zipIn.closeEntry();

            entry = zipIn.getNextEntry();
        }
        zipIn.close();
    }

    private void extractFile(ZipInputStream zipIn, File fileOutput) throws IOException {
        BufferedOutputStream bos = new BufferedOutputStream(new FileOutputStream(fileOutput));
        byte[] bytesIn = new byte[2048];
        int read = 0;
        while ((read = zipIn.read(bytesIn)) != -1) {
            bos.write(bytesIn, 0, read);
        }
        bos.flush();
        bos.close();
    }

    private void deleteDirectory(File fileOrDirectory) {
        if (fileOrDirectory.isDirectory())
            for (File child : fileOrDirectory.listFiles())
                deleteDirectory(child);

        fileOrDirectory.delete();
    }

    public void getGitHubFiles() {
        Call<List<GitHubFile>> gitHubFileList = gitHubApi.getFileList();

        gitHubFileList.enqueue(new Callback<List<GitHubFile>>() {
            @Override
            public void onResponse(Call<List<GitHubFile>> call, Response<List<GitHubFile>> response) {
                if (response.isSuccessful()) {
                    Timber.d("Successful file list from GitHub received");

                    if (onGitHubCallbackListener != null) {
                        onGitHubCallbackListener.onGitHubFileList(response.body());
                    }
                } else {
                    Timber.e("Get GitHub file list error");
                }
            }

            @Override
            public void onFailure(Call<List<GitHubFile>> call, Throwable t) {
                onGitHubCallbackListener.onGitHubFailure(new Exception(context.getString(R.string.error_no_github_connection)));
                Timber.e("GitHub call failed " + t.getMessage());
            }
        });
    }

    public void downloadFile(GitHubFile gitHubFile) {
        Call<ResponseBody> downloadFile = gitHubApi.downloadFile(gitHubFile.getDownloadURL());

        downloadFile.enqueue(new Callback<ResponseBody>() {
            @Override
            public void onResponse(Call<ResponseBody> call, Response<ResponseBody> response) {
                if (response.isSuccessful()) {
                    new AsyncTask<Void, Void, Void>() {
                        @Override
                        protected Void doInBackground(Void... voids) {
                            boolean writtenToDisk = writeResponseBodyToDisk(gitHubFile.getName(), gitHubFile.getSize(), response.body());

                            if (writtenToDisk) {
                                if (onGitHubCallbackListener != null) {
                                    Timber.d("Successful " + gitHubFile.getName() + " file downloaded from " + gitHubFile.getDownloadURL());
                                    onGitHubCallbackListener.onGitHubDownloadFile(new File(context.getFilesDir(), gitHubFile.getName()));
                                }
                            }
                            return null;
                        }
                    }.execute();
                } else {
                    Timber.e("Download failed for URL " + gitHubFile.getDownloadURL());
                }
            }

            @Override
            public void onFailure(Call<ResponseBody> call, Throwable t) {
                onGitHubCallbackListener.onGitHubFailure(new Exception(context.getString(R.string.error_no_github_download) + "(" + t.getMessage() + ")"));
                Timber.e("Download failed " + t.getMessage());
            }
        });
    }

    private boolean writeResponseBodyToDisk(final String filename, final long fileSize, final ResponseBody body) {
        try {
            File zipFile = new File(context.getFilesDir(), filename);

            InputStream inputStream = null;
            OutputStream outputStream = null;

            try {
                byte[] fileReader = new byte[4096];

                long fileSizeDownloaded = 0;

                inputStream = body.byteStream();
                outputStream = new FileOutputStream(zipFile);

                while (true) {
                    int read = inputStream.read(fileReader);

                    if (read == -1) {
                        break;
                    }

                    outputStream.write(fileReader, 0, read);

                    fileSizeDownloaded += read;

                    if (onGitHubCallbackListener != null) {
                        onGitHubCallbackListener.onGitHubDownloadProgressUpdate(fileSizeDownloaded, fileSize);
                    }
                }

                outputStream.flush();

                if (onGitHubCallbackListener != null) {
                    onGitHubCallbackListener.onGitHubDownloadProgressUpdate(fileSizeDownloaded, fileSize);
                }

                return true;
            } catch (IOException e) {
                Timber.e("Error writing to disk " + e);
                return false;
            } finally {
                if (inputStream != null) {
                    inputStream.close();
                }

                if (outputStream != null) {
                    outputStream.close();
                }
            }
        } catch (IOException e) {
            Timber.e("Error writing to disk " + e);
            return false;
        }
    }

    public void setOnGitHubCallbackListener(OnGitHubCallbackListener onGitHubCallbackListener) {
        this.onGitHubCallbackListener = onGitHubCallbackListener;
    }

    public interface OnGitHubCallbackListener {
        void onGitHubFileList(List<GitHubFile> gitHubFileList);
        void onGitHubDownloadFile(File uriFilename);
        void onGitHubDownloadProgressUpdate(long bytesDownloaded, long bytesTotal);
        void onGitHubFailure(Exception ex);
    }

    private interface GitHubApi {
        @GET("repos/oliexdev/openWorkout/contents/pkg")
        Call<List<GitHubFile>> getFileList();
        @Streaming
        @GET
        Call<ResponseBody> downloadFile(@Url String fileUrl);
    }
}
