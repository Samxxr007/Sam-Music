package com.tempo.player;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ClipData;
import android.content.ComponentName;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.database.Cursor;
import android.graphics.Color;
import android.graphics.Insets;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.provider.OpenableColumns;
import android.view.Gravity;
import android.view.View;
import android.view.WindowInsets;
import android.view.inputmethod.EditorInfo;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;
import androidx.media3.common.C;
import androidx.media3.common.MediaItem;
import androidx.media3.common.MediaMetadata;
import androidx.media3.common.PlaybackException;
import androidx.media3.common.Player;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.session.MediaController;
import androidx.media3.session.SessionToken;
import com.google.common.util.concurrent.ListenableFuture;
import org.json.JSONArray;
import org.json.JSONObject;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

@UnstableApi
public final class MainActivity extends Activity {
    private static final int PICK_AUDIO = 10;
    private static final int BACKGROUND = Color.rgb(16, 20, 33);
    private static final int SURFACE = Color.rgb(29, 36, 55);
    private static final int CARD = Color.rgb(23, 29, 46);
    private static final int ACCENT = Color.rgb(196, 241, 120);
    private static final int TEXT = Color.rgb(247, 249, 254);
    private static final int MUTED = Color.rgb(170, 182, 204);

    private final List<Track> local = new ArrayList<>();
    private final ExecutorService searchWorker = Executors.newSingleThreadExecutor();
    private final Handler handler = new Handler(Looper.getMainLooper());
    private List<Track> results = java.util.Collections.emptyList();
    private ListenableFuture<MediaController> connection;
    private MediaController player;
    private Future<?> searchRequest;
    private int searchGeneration;
    private boolean online;
    private boolean dragging;
    private String searchText = "";
    private String searchStatus = "Search Audius by song or artist.";

    private LinearLayout body;
    private LinearLayout dock;
    private Button localTab;
    private Button onlineTab;
    private Button play;
    private Button previous;
    private Button next;
    private Button queue;
    private Button retry;
    private TextView nowTitle;
    private TextView nowArtist;
    private TextView elapsed;
    private TextView total;
    private TextView feedback;
    private SeekBar position;
    private final Player.Listener listener = new Player.Listener() {
        @Override
        public void onEvents(Player activePlayer, Player.Events events) {
            if (events.contains(Player.EVENT_TIMELINE_CHANGED)) releaseUnusedGrants();
            renderPlayer();
        }
    };
    private final Runnable ticker = new Runnable() {
        @Override
        public void run() {
            renderPosition();
            handler.postDelayed(this, 500);
        }
    };

    @Override
    protected void onCreate(Bundle saved) {
        super.onCreate(saved);
        loadLocal();
        if (saved != null) {
            online = saved.getBoolean("online");
            searchText = saved.getString("search", "");
        }
        LinearLayout screen = column();
        screen.setBackgroundColor(BACKGROUND);
        if (Build.VERSION.SDK_INT >= 30) {
            getWindow().setDecorFitsSystemWindows(false);
            screen.setOnApplyWindowInsetsListener((view, windowInsets) -> {
                Insets bars = windowInsets.getInsets(WindowInsets.Type.systemBars()
                        | WindowInsets.Type.displayCutout() | WindowInsets.Type.ime());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
                return windowInsets;
            });
        } else {
            getWindow().setSoftInputMode(android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        }

        LinearLayout header = column();
        header.setPadding(dp(20), dp(12), dp(20), dp(8));
        TextView name = label("Tempo", 32, ACCENT);
        name.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        header.addView(name);
        LinearLayout tabs = row();
        localTab = button("On my phone", false);
        onlineTab = button("Online", false);
        localTab.setOnClickListener(v -> showMode(false));
        onlineTab.setOnClickListener(v -> showMode(true));
        tabs.addView(localTab, weighted());
        gap(tabs, 8);
        tabs.addView(onlineTab, weighted());
        header.addView(tabs);
        screen.addView(header);

        ScrollView scroll = new ScrollView(this);
        scroll.setFillViewport(true);
        body = column();
        body.setPadding(dp(20), dp(6), dp(20), dp(14));
        scroll.addView(body);
        screen.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));

        buildDock();
        screen.addView(dock);
        setContentView(screen);
        showMode(online);
        connect();
    }

    @Override
    protected void onStart() {
        super.onStart();
        handler.post(ticker);
    }

    @Override
    protected void onStop() {
        handler.removeCallbacks(ticker);
        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle out) {
        out.putBoolean("online", online);
        EditText input = body.findViewWithTag("catalog-query");
        out.putString("search", input == null ? searchText : input.getText().toString());
        super.onSaveInstanceState(out);
    }

    @Override
    protected void onDestroy() {
        if (searchRequest != null) searchRequest.cancel(true);
        searchWorker.shutdownNow();
        if (player != null) player.removeListener(listener);
        if (connection != null) MediaController.releaseFuture(connection);
        super.onDestroy();
    }

    private void connect() {
        SessionToken token = new SessionToken(this, new ComponentName(this, PlaybackService.class));
        connection = new MediaController.Builder(this, token).buildAsync();
        connection.addListener(() -> {
            if (isDestroyed()) return;
            try {
                player = connection.get();
                player.addListener(listener);
                renderPlayer();
            } catch (Exception error) {
                nowTitle.setText("Player unavailable");
                nowArtist.setText("Reopen Tempo to reconnect.");
            }
        }, handler::post);
    }

    private void showMode(boolean showOnline) {
        EditText existing = body.findViewWithTag("catalog-query");
        if (existing != null) searchText = existing.getText().toString();
        online = showOnline;
        styleButton(localTab, !online);
        styleButton(onlineTab, online);
        body.removeAllViews();
        if (online) {
            buildSearch();
        } else {
            Button add = button("Add audio files", false);
            add.setOnClickListener(v -> pickAudio());
            body.addView(add);
            if (local.isEmpty()) {
                addHint(body, "Choose audio files from your phone to start listening offline.");
            }
            addTracks(body, local, true);
        }
    }

    private void buildSearch() {
        LinearLayout controls = row();
        EditText input = new EditText(this);
        input.setTag("catalog-query");
        input.setSingleLine(true);
        input.setTextSize(16);
        input.setTextColor(TEXT);
        input.setHintTextColor(MUTED);
        input.setPadding(dp(12), 0, dp(12), 0);
        input.setBackground(rounded(SURFACE, 12));
        input.setHint("Song or artist");
        input.setContentDescription("Search songs or artists");
        input.setText(searchText);
        input.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        controls.addView(input, weighted());
        gap(controls, 8);
        Button search = button("Search", true);
        controls.addView(search);
        body.addView(controls);

        LinearLayout resultView = column();
        body.addView(resultView);
        drawResults(resultView);
        search.setOnClickListener(v -> runSearch(input, resultView));
        input.setOnEditorActionListener((view, action, event) -> {
            if (action != EditorInfo.IME_ACTION_SEARCH) return false;
            runSearch(input, resultView);
            return true;
        });
    }

    private void runSearch(EditText input, LinearLayout resultView) {
        String query = input.getText().toString().trim();
        if (query.isEmpty()) {
            input.setError("Enter a song or artist");
            return;
        }
        getSystemService(InputMethodManager.class).hideSoftInputFromWindow(input.getWindowToken(), 0);
        searchText = query;
        int generation = ++searchGeneration;
        if (searchRequest != null) searchRequest.cancel(true);
        results = java.util.Collections.emptyList();
        searchStatus = "Searching Audius…";
        drawResults(resultView);
        searchRequest = searchWorker.submit(() -> {
            List<Track> found = java.util.Collections.emptyList();
            String status;
            try {
                found = Catalog.search(query);
                status = found.isEmpty() ? "No playable tracks found on Audius." : "Audius results";
            } catch (Exception error) {
                status = "Search unavailable. Check your connection and tap Search to retry.";
            }
            List<Track> completed = found;
            String message = status;
            runOnUiThread(() -> {
                if (isDestroyed() || generation != searchGeneration) return;
                results = completed;
                searchStatus = message;
                if (online) {
                    LinearLayout currentResults = body.findViewWithTag("catalog-results");
                    if (currentResults != null) drawResults(currentResults);
                }
            });
        });
    }

    private void drawResults(LinearLayout container) {
        container.setTag("catalog-results");
        container.removeAllViews();
        addHint(container, searchStatus);
        addTracks(container, results, false);
        if (!searchText.trim().isEmpty()) {
            Button external = button("Search in YouTube Music", false);
            external.setOnClickListener(v -> {
                EditText input = body.findViewWithTag("catalog-query");
                if (input == null) return;
                String query = input.getText().toString().trim();
                if (query.isEmpty()) {
                    input.setError("Enter a song or artist");
                    return;
                }
                Uri destination = Uri.parse("https://music.youtube.com/search").buildUpon()
                        .appendQueryParameter("q", query).build();
                try {
                    startActivity(new Intent(Intent.ACTION_VIEW, destination));
                } catch (android.content.ActivityNotFoundException error) {
                    toast("No app can open YouTube Music.");
                }
            });
            container.addView(external);
        }
    }

    private void addTracks(LinearLayout container, List<Track> tracks, boolean removable) {
        for (int i = 0; i < tracks.size(); i++) {
            int index = i;
            Track track = tracks.get(i);
            LinearLayout entry = row();
            entry.setBackground(rounded(CARD, 14));
            entry.setGravity(Gravity.CENTER_VERTICAL);
            entry.setPadding(dp(14), dp(8), dp(8), dp(8));
            LinearLayout words = column();
            TextView title = label(track.title(), 16, TEXT);
            title.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
            title.setMaxLines(2);
            words.addView(title);
            words.addView(label(track.artist(), 13, MUTED));
            words.setOnClickListener(v -> startTrack(tracks, index));
            entry.addView(words, new LinearLayout.LayoutParams(0, -2, 1));
            Button start = button("▶", false);
            start.setContentDescription("Play " + track.title());
            start.setOnClickListener(v -> startTrack(tracks, index));
            entry.addView(start);
            if (removable) {
                Button more = button("⋮", false);
                more.setContentDescription("Options for " + track.title());
                more.setOnClickListener(v -> new AlertDialog.Builder(this)
                        .setTitle(track.title())
                        .setItems(new String[]{"Remove from Tempo"}, (dialog, which) -> {
                            local.remove(track);
                            saveLocal();
                            // Keep the file grant until it is no longer in the active queue.
                            releaseUnusedGrants();
                            showMode(false);
                        }).show());
                entry.addView(more);
            }
            LinearLayout.LayoutParams spacing = new LinearLayout.LayoutParams(-1, -2);
            spacing.bottomMargin = dp(8);
            container.addView(entry, spacing);
        }
    }

    private void pickAudio() {
        Intent picker = new Intent(Intent.ACTION_OPEN_DOCUMENT)
                .addCategory(Intent.CATEGORY_OPENABLE)
                .setType("audio/*")
                .putExtra(Intent.EXTRA_ALLOW_MULTIPLE, true)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION);
        try {
            startActivityForResult(picker, PICK_AUDIO);
        } catch (android.content.ActivityNotFoundException error) {
            toast("Your phone has no file picker.");
        }
    }

    @Override
    protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        if (requestCode != PICK_AUDIO || resultCode != RESULT_OK || data == null) return;
        int failed = 0;
        ClipData files = data.getClipData();
        if (files != null) {
            for (int i = 0; i < files.getItemCount(); i++) {
                if (!importAudio(files.getItemAt(i).getUri())) failed++;
            }
        } else if (data.getData() != null && !importAudio(data.getData())) {
            failed++;
        }
        saveLocal();
        showMode(false);
        if (failed > 0) toast("Some files couldn't be added. Try selecting them again.");
    }

    private boolean importAudio(Uri uri) {
        if (uri == null) return false;
        for (Track track : local) {
            if (track.uri().equals(uri)) return true;
        }
        try {
            getContentResolver().takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION);
        } catch (SecurityException error) {
            return false;
        }
        String title = "Audio file";
        try (Cursor cursor = getContentResolver().query(uri,
                new String[]{OpenableColumns.DISPLAY_NAME}, null, null, null)) {
            if (cursor != null && cursor.moveToFirst() && !cursor.isNull(0)) title = cursor.getString(0);
        } catch (RuntimeException ignored) {
            // The document can still be played when display metadata is missing.
        }
        local.add(new Track(uri, title, "On my phone"));
        return true;
    }

    private SharedPreferences library() {
        return getSharedPreferences("tempo-library", MODE_PRIVATE);
    }

    private void loadLocal() {
        try {
            JSONArray stored = new JSONArray(library().getString("tracks", "[]"));
            for (int i = 0; i < stored.length(); i++) {
                JSONObject track = stored.optJSONObject(i);
                if (track != null && track.has("uri")) {
                    local.add(new Track(Uri.parse(track.getString("uri")), track.optString("title"),
                            "On my phone"));
                }
            }
        } catch (org.json.JSONException ignored) {
            // Leave the app usable if the stored library cannot be read.
        }
    }

    private void saveLocal() {
        JSONArray stored = new JSONArray();
        for (Track track : local) {
            JSONObject row = new JSONObject();
            try {
                row.put("uri", track.uri().toString());
                row.put("title", track.title());
                stored.put(row);
            } catch (org.json.JSONException error) {
                throw new IllegalStateException(error);
            }
        }
        library().edit().putString("tracks", stored.toString()).apply();
    }

    private void releaseUnusedGrants() {
        if (player == null) return;
        List<String> retained = new ArrayList<>();
        for (Track track : local) retained.add(track.uri().toString());
        for (int i = 0; i < player.getMediaItemCount(); i++) retained.add(player.getMediaItemAt(i).mediaId);
        getContentResolver().getPersistedUriPermissions().forEach(permission -> {
            if (!retained.contains(permission.getUri().toString())) {
                try {
                    getContentResolver().releasePersistableUriPermission(permission.getUri(),
                            Intent.FLAG_GRANT_READ_URI_PERMISSION);
                } catch (SecurityException ignored) {
                    // The provider may have already revoked access.
                }
            }
        });
    }

    private void startTrack(List<Track> tracks, int index) {
        if (player == null) {
            toast("Player is still connecting. Try again in a moment.");
            return;
        }
        List<MediaItem> items = new ArrayList<>();
        for (Track track : tracks) items.add(track.item());
        player.setMediaItems(items, index, C.TIME_UNSET);
        player.prepare();
        player.play();
    }

    private void buildDock() {
        dock = column();
        dock.setPadding(dp(20), dp(10), dp(20), dp(10));
        dock.setBackgroundColor(SURFACE);
        nowTitle = label("Choose a track", 17, TEXT);
        nowTitle.setTypeface(Typeface.DEFAULT, Typeface.BOLD);
        nowTitle.setMaxLines(1);
        nowTitle.setEllipsize(android.text.TextUtils.TruncateAt.END);
        nowArtist = label("", 13, MUTED);
        dock.addView(nowTitle);
        dock.addView(nowArtist);
        feedback = label("", 13, ACCENT);
        dock.addView(feedback);
        LinearLayout progress = row();
        progress.setGravity(Gravity.CENTER_VERTICAL);
        elapsed = label("0:00", 12, MUTED);
        total = label("0:00", 12, MUTED);
        position = new SeekBar(this);
        position.setContentDescription("Playback position");
        position.setMax(1000);
        position.setProgressTintList(ColorStateList.valueOf(ACCENT));
        position.setThumbTintList(ColorStateList.valueOf(ACCENT));
        position.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
            @Override public void onStopTrackingTouch(SeekBar bar) {
                dragging = false;
                seekToProgress(bar.getProgress());
            }
            @Override public void onProgressChanged(SeekBar bar, int progressValue, boolean fromUser) {
                if (fromUser && !dragging) seekToProgress(progressValue);
            }
        });
        progress.addView(elapsed);
        progress.addView(position, new LinearLayout.LayoutParams(0, dp(40), 1));
        progress.addView(total);
        dock.addView(progress);

        LinearLayout buttons = row();
        previous = button("⏮", false);
        previous.setContentDescription("Previous track");
        previous.setOnClickListener(v -> player.seekToPrevious());
        next = button("⏭", false);
        next.setContentDescription("Next track");
        next.setOnClickListener(v -> {
            player.seekToNextMediaItem();
            if (player.getPlaybackState() == Player.STATE_IDLE) {
                player.prepare();
                player.play();
            }
        });
        play = button("Play", true);
        play.setOnClickListener(v -> togglePlay());
        queue = button("Queue", false);
        queue.setOnClickListener(v -> showQueue());
        buttons.addView(previous);
        gap(buttons, 6);
        buttons.addView(play, weighted());
        gap(buttons, 6);
        buttons.addView(next);
        gap(buttons, 6);
        buttons.addView(queue);
        dock.addView(buttons);
        retry = button("Retry track", false);
        retry.setOnClickListener(v -> {
            player.prepare();
            player.play();
        });
        dock.addView(retry);
        renderPlayer();
    }

    private void seekToProgress(int value) {
        if (player != null && player.getDuration() > 0 && player.isCurrentMediaItemSeekable()) {
            player.seekTo(player.getDuration() * value / 1000);
        }
    }

    private void togglePlay() {
        if (player.getPlayWhenReady() && player.getPlaybackState() != Player.STATE_ENDED
                && player.getPlayerError() == null) {
            player.pause();
            return;
        }
        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
        if (player.getPlaybackState() == Player.STATE_ENDED) player.seekToDefaultPosition();
        player.play();
    }

    private void showQueue() {
        int count = player.getMediaItemCount();
        String[] titles = new String[count];
        for (int i = 0; i < count; i++) {
            CharSequence title = player.getMediaItemAt(i).mediaMetadata.title;
            titles[i] = title == null ? "Track " + (i + 1) : title.toString();
        }
        new AlertDialog.Builder(this).setTitle("Queue")
                .setSingleChoiceItems(titles, player.getCurrentMediaItemIndex(), (dialog, item) -> {
                    if (item < player.getMediaItemCount()) {
                        player.seekToDefaultPosition(item);
                        if (player.getPlaybackState() == Player.STATE_IDLE) player.prepare();
                        player.play();
                    }
                    dialog.dismiss();
                })
                .setNegativeButton("Close", null).show();
    }

    private void renderPlayer() {
        boolean hasTrack = player != null && player.getCurrentMediaItem() != null;
        MediaMetadata details = hasTrack ? player.getMediaMetadata() : MediaMetadata.EMPTY;
        nowTitle.setText(details.title == null ? "Choose a track" : details.title);
        nowArtist.setText(details.artist == null ? "" : details.artist);
        nowArtist.setVisibility(details.artist == null ? View.GONE : View.VISIBLE);
        PlaybackException error = hasTrack ? player.getPlayerError() : null;
        boolean buffering = hasTrack && player.getPlaybackState() == Player.STATE_BUFFERING;
        feedback.setVisibility(error != null || buffering ? View.VISIBLE : View.GONE);
        if (error != null) {
            boolean localTrack = player.getCurrentMediaItem().mediaId.startsWith("content:");
            if (localTrack) {
                feedback.setText("Can't play this file. Re-add it if it was moved, or try another track.");
            } else if (error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_FAILED
                    || error.errorCode == PlaybackException.ERROR_CODE_IO_NETWORK_CONNECTION_TIMEOUT) {
                feedback.setText("Connection interrupted. Retry when you're back online.");
            } else {
                feedback.setText("This stream is unavailable. Retry or skip to the next track.");
            }
        } else if (buffering) {
            feedback.setText("Buffering…");
        }
        retry.setVisibility(error == null ? View.GONE : View.VISIBLE);
        play.setEnabled(hasTrack);
        previous.setEnabled(hasTrack);
        next.setEnabled(hasTrack && player.hasNextMediaItem());
        queue.setEnabled(hasTrack);
        boolean wantsPlayback = hasTrack && error == null && player.getPlayWhenReady()
                && player.getPlaybackState() != Player.STATE_ENDED;
        play.setText(wantsPlayback ? "Pause" : "Play");
        renderPosition();
    }

    private void renderPosition() {
        long duration = player == null ? 0 : Math.max(0, player.getDuration());
        long current = player == null ? 0 : Math.max(0, player.getCurrentPosition());
        elapsed.setText(time(current));
        total.setText(time(duration));
        position.setEnabled(duration > 0 && player.isCurrentMediaItemSeekable());
        if (!dragging) {
            position.setProgress(duration > 0 ? (int) (Math.min(current, duration) * 1000 / duration) : 0);
        }
    }

    private static String time(long milliseconds) {
        long seconds = milliseconds / 1000;
        return String.format(Locale.ROOT, "%d:%02d", seconds / 60, seconds % 60);
    }

    private void addHint(LinearLayout parent, String text) {
        TextView hint = label(text, 14, MUTED);
        hint.setPadding(0, dp(13), 0, dp(13));
        parent.addView(hint);
    }

    private TextView label(String value, int size, int color) {
        TextView label = new TextView(this);
        label.setText(value);
        label.setTextSize(size);
        label.setTextColor(color);
        return label;
    }

    private Button button(String title, boolean selected) {
        Button button = new Button(this);
        button.setText(title);
        button.setAllCaps(false);
        button.setTextSize(14);
        button.setMinWidth(dp(45));
        button.setMinimumWidth(dp(45));
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setPadding(dp(10), 0, dp(10), 0);
        styleButton(button, selected);
        return button;
    }

    private void styleButton(Button button, boolean selected) {
        button.setTextColor(new ColorStateList(new int[][]{new int[]{-android.R.attr.state_enabled}, new int[]{}},
                new int[]{MUTED, selected ? BACKGROUND : TEXT}));
        button.setBackground(new android.graphics.drawable.RippleDrawable(
                ColorStateList.valueOf(0x33858F9F), rounded(selected ? ACCENT : SURFACE, 12), null));
        button.setStateListAnimator(null);
    }

    private GradientDrawable rounded(int color, int radius) {
        GradientDrawable background = new GradientDrawable();
        background.setCornerRadius(dp(radius));
        background.setColor(color);
        return background;
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);
        layout.setOrientation(LinearLayout.VERTICAL);
        return layout;
    }

    private LinearLayout row() {
        return new LinearLayout(this);
    }

    private LinearLayout.LayoutParams weighted() {
        return new LinearLayout.LayoutParams(0, dp(48), 1);
    }

    private void gap(LinearLayout layout, int width) {
        layout.addView(new View(this), new LinearLayout.LayoutParams(dp(width), 1));
    }

    private int dp(int value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private void toast(String text) {
        Toast.makeText(this, text, Toast.LENGTH_LONG).show();
    }
}
