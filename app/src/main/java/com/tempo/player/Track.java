package com.tempo.player;

import android.net.Uri;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;

record Track(Uri uri, String title, String artist) {
    MediaItem item() {
        return new MediaItem.Builder()
                .setMediaId(uri.toString())
                .setUri(uri)
                .setMediaMetadata(new MediaMetadata.Builder()
                        .setTitle(title).setArtist(artist).build())
                .build();
    }
}
