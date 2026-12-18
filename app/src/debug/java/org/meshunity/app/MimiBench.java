// SPDX-License-Identifier: GPL-3.0-only
package org.meshunity.app;

import android.app.Activity;
import android.content.Context;
import android.os.Bundle;
import android.view.WindowManager;
import android.widget.TextView;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;

/**
 * Debug builds only. Reads files/bench/in.wav (16-bit mono PCM), sends it through Mimi and Codec2 1300 and writes
 * out-mimi.wav, out-codec2.wav and result.txt (sizes and times) next to it. An activity, so the process stays in the
 * foreground while a slow phone works (a broadcast receiver is killed after a minute).
 */
public final class MimiBench extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        TextView view = new TextView(this);
        view.setText("Mimi bench…");
        setContentView(view);
        getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        Context context = getApplicationContext();
        new Thread(() -> {
            File dir = new File(context.getFilesDir(), "bench");
            StringBuilder report = new StringBuilder();
            try {
                byte[] wav = Files.readAllBytes(new File(dir, "in.wav").toPath());
                ByteBuffer b = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN);
                int rate = b.getInt(24), data = 44;
                short[] pcm = new short[(wav.length - data) / 2];
                for (int i = 0; i < pcm.length; i++) pcm[i] = b.getShort(data + 2 * i);
                report.append("input ").append(pcm.length * 1000L / rate).append(" ms at ").append(rate).append(" Hz\n");
                short[] speech = Pcm.normalize(Pcm.resample(pcm, rate, MimiClip.RATE));
                MimiModel mimi = new MimiModel(new File(context.getFilesDir(), "mimi"));
                for (int round = 0; round < 1; round++) {
                    long t0 = System.nanoTime();
                    byte[] clip = mimi.encode(speech);
                    long t1 = System.nanoTime();
                    short[] back = mimi.decode(clip);
                    long t2 = System.nanoTime();
                    report.append("mimi round ").append(round).append(": ").append(clip.length).append(" B, encode ")
                            .append((t1 - t0) / 1_000_000).append(" ms, decode ").append((t2 - t1) / 1_000_000).append(" ms\n");
                    write(new File(dir, "out-mimi.wav"), Pcm.wav(back, MimiClip.RATE));
                }
                short[] narrow = Pcm.normalize(Pcm.resample(pcm, rate, Codec2Clip.RATE));
                long t0 = System.nanoTime();
                byte[] c2 = Codec2.encodeClip(Codec2Clip.MODE_1300, narrow);
                short[] c2back = Codec2.decodeClip(c2);
                report.append("codec2 1300: ").append(c2.length).append(" B, both ways ")
                        .append((System.nanoTime() - t0) / 1_000_000).append(" ms\n");
                write(new File(dir, "out-codec2.wav"), Pcm.wav(c2back, Codec2Clip.RATE));
                Runtime rt = Runtime.getRuntime();
                report.append("java heap used ").append((rt.totalMemory() - rt.freeMemory()) >> 20).append(" MB of ")
                        .append(rt.maxMemory() >> 20).append(" MB\n");
            } catch (Throwable error) {
                report.append("FAILED: ").append(error).append('\n');
                for (Throwable c = error.getCause(); c != null; c = c.getCause()) report.append("  cause: ").append(c).append('\n');
            }
            try { write(new File(dir, "result.txt"), report.toString().getBytes("UTF-8")); } catch (IOException ignored) { }
            android.util.Log.i("MeshUnity/Mimi", report.toString());
            runOnUiThread(() -> view.setText(report));
        }).start();
    }

    private static void write(File file, byte[] bytes) throws IOException {
        try (FileOutputStream out = new FileOutputStream(file)) { out.write(bytes); }
    }
}
