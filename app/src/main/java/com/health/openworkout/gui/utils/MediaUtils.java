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

package com.health.openworkout.gui.utils;

import android.content.Context;
import android.net.Uri;
import android.webkit.MimeTypeMap;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.util.UUID;

/**
 * Copies a photo or video the user picked into the app's own storage.
 * A picked file is only lent to the app until the next restart; a copy stays
 * available for good and is included in backups.
 */
public class MediaUtils {
    private MediaUtils() {
    }

    /** @param kind "images" or "videos"; returns a file:// uri string for the copy. */
    public static String copyToAppStorage(Context context, Uri source, String kind) throws IOException {
        String ext = null;
        String mime = context.getContentResolver().getType(source);
        if (mime != null) {
            ext = MimeTypeMap.getSingleton().getExtensionFromMimeType(mime);
        }
        if (ext == null) {
            ext = kind.equals("videos") ? "mp4" : "jpg";
        }
        File dir = new File(context.getFilesDir(), "media/" + kind);
        if (!dir.isDirectory() && !dir.mkdirs()) {
            throw new IOException("Cannot create " + dir);
        }
        File target = new File(dir, UUID.randomUUID().toString() + "." + ext);
        try (InputStream in = context.getContentResolver().openInputStream(source);
             OutputStream out = new FileOutputStream(target)) {
            if (in == null) {
                throw new IOException("Cannot read the chosen file");
            }
            byte[] buf = new byte[16384];
            int n;
            while ((n = in.read(buf)) > 0) {
                out.write(buf, 0, n);
            }
        }
        return Uri.fromFile(target).toString();
    }
}
