// SPDX-License-Identifier: Apache-2.0
package org.resona.android;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioDeviceInfo;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

/**
 * Clear speaker: a low tone at full volume shakes dust and water out of
 * the speaker grille. 165 Hz moves the cone a long way without being
 * harsh; it fades in and out so nothing clicks. The media volume goes back
 * to where it was afterwards.
 */
final class ClearSpeaker {
    interface Listener {
        void tick(int secondsLeft);  // 0 = finished or stopped
    }

    static final int SECONDS = 30;
    private static final int RATE = 48000;
    private static final double HZ = 165;

    private static ClearSpeaker sRunning;

    private final Context mContext;
    private final Listener mListener;
    private final Handler mMain = new Handler(Looper.getMainLooper());
    private volatile boolean mStop;

    private ClearSpeaker(Context c, Listener l) {
        mContext = c.getApplicationContext();
        mListener = l;
    }

    static boolean running() {
        return sRunning != null;
    }

    /** The built-in speaker, if nothing else (headphones, Bluetooth) takes media now. */
    static AudioDeviceInfo speaker(Context c) {
        AudioManager am = c.getSystemService(AudioManager.class);
        AudioDeviceInfo out = ResonaHardware.mediaOutput(am);
        if (out != null && out.getType() != AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return null;
        for (AudioDeviceInfo d : am.getDevices(AudioManager.GET_DEVICES_OUTPUTS)) {
            if (d.getType() == AudioDeviceInfo.TYPE_BUILTIN_SPEAKER) return d;
        }
        return null;
    }

    static synchronized boolean start(Context c, Listener l) {
        if (sRunning != null) return false;
        AudioDeviceInfo spk = speaker(c);
        if (spk == null) return false;
        sRunning = new ClearSpeaker(c, l);
        sRunning.run(spk);
        return true;
    }

    static synchronized void stop() {
        if (sRunning != null) sRunning.mStop = true;
    }

    private void run(AudioDeviceInfo spk) {
        new Thread(() -> {
            AudioManager am = mContext.getSystemService(AudioManager.class);
            int vol = am.getStreamVolume(AudioManager.STREAM_MUSIC);
            am.setStreamVolume(AudioManager.STREAM_MUSIC,
                    am.getStreamMaxVolume(AudioManager.STREAM_MUSIC), 0);
            int frames = RATE / 10;
            AudioTrack t = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_MEDIA)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                            .build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
                            .setSampleRate(RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                            .build())
                    .setBufferSizeInBytes(frames * 2 * 4 * 2)
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();
            t.setPreferredDevice(spk);
            t.play();
            float[] buf = new float[frames * 2];
            long n = 0, total = (long) RATE * SECONDS, fade = RATE / 2;
            int lastLeft = -1;
            while (n < total && !mStop && speaker(mContext) != null) {
                for (int i = 0; i < frames; i++, n++) {
                    double g = Math.min(1.0, Math.min(n, total - n) / (double) fade);
                    float v = (float) (0.9 * g * Math.sin(2 * Math.PI * HZ * n / RATE));
                    buf[2 * i] = v;
                    buf[2 * i + 1] = v;
                }
                t.write(buf, 0, buf.length, AudioTrack.WRITE_BLOCKING);
                int left = (int) ((total - n + RATE - 1) / RATE);
                if (left != lastLeft) {
                    lastLeft = left;
                    mMain.post(() -> mListener.tick(left));
                }
            }
            if (mStop || n < total) {
                // Stopped early: fade the tail so it doesn't pop
                for (int i = 0; i < frames; i++) {
                    float g = 1f - i / (float) frames;
                    float v = (float) (0.9 * g * Math.sin(2 * Math.PI * HZ * (n + i) / RATE));
                    buf[2 * i] = v;
                    buf[2 * i + 1] = v;
                }
                t.write(buf, 0, buf.length, AudioTrack.WRITE_BLOCKING);
            }
            t.stop();
            t.release();
            am.setStreamVolume(AudioManager.STREAM_MUSIC, vol, 0);
            synchronized (ClearSpeaker.class) {
                sRunning = null;
            }
            mMain.post(() -> mListener.tick(0));
        }).start();
    }
}
