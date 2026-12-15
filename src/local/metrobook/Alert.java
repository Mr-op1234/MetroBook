package local.metrobook;

import android.content.Context;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.media.MediaPlayer;
import android.media.RingtoneManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Looper;
import android.os.VibrationEffect;
import android.os.Vibrator;

/**
 * Tells the user, with the phone in a pocket, that the automation has finished: one second of
 * vibration and two seconds of loud beep.
 */
final class Alert {
    private static final int DURATION_MS = 2000;
    private static final int SAMPLE_RATE = 22050;
    /** Phone speakers are loudest and most piercing around here. */
    private static final int PITCH_HZ = 2700;

    private Alert() {
    }

    static void notifyDone(Context context) {
        Context app = context.getApplicationContext();
        vibrate(app);
        beep(app);
    }

    private static void vibrate(Context context) {
        Vibrator vibrator = (Vibrator) context.getSystemService(Context.VIBRATOR_SERVICE);
        if (vibrator == null || !vibrator.hasVibrator()) {
            return;
        }
        // Accessibility usage is the one an accessibility service is meant to use. Many phones
        // switch off the alarm and notification categories, which silently drops the buzz.
        vibrator.vibrate(VibrationEffect.createOneShot(DURATION_MS, 255),
                new AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_ACCESSIBILITY).build());
    }

    /**
     * The phone's own alarm sound, which is made to be loud, cut off after a second.
     *
     * @return false if the phone has no alarm sound that can be played
     */
    private static boolean playAlarmSound(Context context, AudioManager audio, int before) {
        Uri uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM);
        if (uri == null) {
            uri = RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM);
        }
        if (uri == null) {
            return false;
        }
        try {
            MediaPlayer player = new MediaPlayer();
            player.setAudioAttributes(new AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ALARM)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build());
            player.setDataSource(context, uri);
            player.setVolume(1f, 1f);
            player.prepare();
            player.start();
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                player.release();
                if (audio != null && before >= 0) {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, before, 0);
                }
            }, DURATION_MS);
            return true;
        } catch (java.io.IOException | RuntimeException e) {
            return false;
        }
    }

    /** A full-strength square wave on the alarm volume, which is raised for the second. */
    private static void beep(Context context) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        int before = -1;
        try {
            if (audio != null) {
                before = audio.getStreamVolume(AudioManager.STREAM_ALARM);
                audio.setStreamVolume(AudioManager.STREAM_ALARM,
                        audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0);
            }
            if (playAlarmSound(context, audio, before)) {
                return;
            }
            int samples = SAMPLE_RATE * DURATION_MS / 1000;
            short[] wave = new short[samples];
            int half = SAMPLE_RATE / PITCH_HZ / 2;
            for (int i = 0; i < samples; i++) {
                wave[i] = (short) ((i / half) % 2 == 0 ? Short.MAX_VALUE : Short.MIN_VALUE);
            }
            AudioTrack track = new AudioTrack.Builder()
                    .setAudioAttributes(new AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ALARM)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                    .setAudioFormat(new AudioFormat.Builder()
                            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                            .setSampleRate(SAMPLE_RATE)
                            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .setBufferSizeInBytes(samples * 2)
                    .build();
            track.write(wave, 0, samples);
            track.setVolume(1f);
            track.play();
            int restore = before;
            new Handler(Looper.getMainLooper()).postDelayed(() -> {
                track.release();
                if (audio != null && restore >= 0) {
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, restore, 0);
                }
            }, DURATION_MS + 200);
        } catch (RuntimeException e) {
            // No sound is possible; put the volume back, the vibration still happens.
            if (audio != null && before >= 0) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, before, 0);
            }
        }
    }
}
