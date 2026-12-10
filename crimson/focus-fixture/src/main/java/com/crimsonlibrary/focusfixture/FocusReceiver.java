package com.crimsonlibrary.focusfixture;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;

/** Independent test APK only. Holds audio focus until the test requests abandonment. */
public final class FocusReceiver extends BroadcastReceiver {
    private static final AudioManager.OnAudioFocusChangeListener LISTENER = change -> { };
    @Override public void onReceive(Context context, Intent intent) {
        AudioManager audio = (AudioManager) context.getSystemService(Context.AUDIO_SERVICE);
        String action = intent.getAction();
        if ("test.ABANDON".equals(action)) audio.abandonAudioFocus(LISTENER);
        else if ("test.TRANSIENT".equals(action)) audio.requestAudioFocus(LISTENER, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN_TRANSIENT);
        else if ("test.PERMANENT".equals(action)) audio.requestAudioFocus(LISTENER, AudioManager.STREAM_MUSIC, AudioManager.AUDIOFOCUS_GAIN);
    }
}
