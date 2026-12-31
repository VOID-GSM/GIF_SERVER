package com.example.gifserverv2.global.file;

import java.util.Locale;
import java.util.Set;

public final class ImageFileExtensions {

    public static final Set<String> ALL = Set.of("png", "jpg", "jpeg", "gif", "webp");

    public static String extensionOf(String filename) {
        if (filename == null) {
            return "";
        }
        int dot = filename.lastIndexOf('.');
        return dot < 0 ? "" : filename.substring(dot + 1);
    }

    public static boolean isImage(String filename) {
        return ALL.contains(extensionOf(filename).toLowerCase(Locale.ROOT));
    }

    private ImageFileExtensions() {
    }
}
