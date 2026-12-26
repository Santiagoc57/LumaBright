package com.lumacontrol.android;

import java.io.File;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;

/** Keeps the last crash in files/crash.txt, so it can go with «Contar un problema». It never leaves the phone by itself. */
public class App extends android.app.Application {
    @Override protected void attachBaseContext(android.content.Context c) { super.attachBaseContext(c); L.init(this); }
    @Override public void onCreate() {
        super.onCreate();
        new Thread(() -> { try { Weekly.start(this); Cloud.start(this); } catch (Throwable ignored) { } }, "weekly").start();
        Thread.UncaughtExceptionHandler prev = Thread.getDefaultUncaughtExceptionHandler();
        Thread.setDefaultUncaughtExceptionHandler((t, e) -> {
            try {
                StringWriter sw = new StringWriter();
                e.printStackTrace(new PrintWriter(sw));
                java.nio.file.Files.write(new File(getFilesDir(), "crash.txt").toPath(), (new java.util.Date() + "\n\n" + sw).getBytes(StandardCharsets.UTF_8));
            } catch (Throwable ignored) { }
            if (prev != null) prev.uncaughtException(t, e);
        });
    }
}
