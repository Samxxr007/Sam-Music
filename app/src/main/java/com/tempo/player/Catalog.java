package com.tempo.player;

import android.net.Uri;
import org.json.JSONArray;
import org.json.JSONObject;
import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

final class Catalog {
    private static final String HOST = "https://api.audius.co/v1/tracks";

    static List<Track> search(String query) throws Exception {
        Uri endpoint = Uri.parse(HOST + "/search").buildUpon()
                .appendQueryParameter("query", query)
                .appendQueryParameter("limit", "30")
                .appendQueryParameter("app_name", "Tempo")
                .build();
        HttpURLConnection connection = (HttpURLConnection) new URL(endpoint.toString()).openConnection();
        connection.setConnectTimeout(8000);
        connection.setReadTimeout(8000);
        connection.setRequestProperty("Accept", "application/json");
        try {
            if (connection.getResponseCode() != HttpURLConnection.HTTP_OK) {
                throw new java.io.IOException("Search HTTP " + connection.getResponseCode());
            }
            try (InputStream body = connection.getInputStream()) {
                ByteArrayOutputStream buffer = new ByteArrayOutputStream();
                byte[] chunk = new byte[8192];
                int count;
                while ((count = body.read(chunk)) != -1) {
                    if (buffer.size() + count > 2_000_000) {
                        throw new java.io.IOException("Search response too large");
                    }
                    buffer.write(chunk, 0, count);
                }
                return parse(new String(buffer.toByteArray(), StandardCharsets.UTF_8));
            }
        } finally {
            connection.disconnect();
        }
    }

    static List<Track> parse(String response) throws Exception {
        JSONArray data = new JSONObject(response).getJSONArray("data");
        List<Track> tracks = new ArrayList<>();
        for (int i = 0; i < data.length(); i++) {
            JSONObject row = data.optJSONObject(i);
            if (row == null || row.optBoolean("is_stream_gated") || row.optBoolean("is_unlisted")
                    || !row.optBoolean("is_streamable", true) || row.optBoolean("is_delete")
                    || !row.optBoolean("is_available", true)) continue;
            JSONObject access = row.optJSONObject("access");
            if (access != null && !access.optBoolean("stream", true)) continue;
            String id = row.optString("id");
            if (id.trim().isEmpty() || "null".equals(id)) continue;
            JSONObject user = row.optJSONObject("user");
            Uri stream = Uri.parse(HOST).buildUpon().appendPath(id).appendPath("stream")
                    .appendQueryParameter("app_name", "Tempo").build();
            tracks.add(new Track(stream, row.optString("title", "Untitled"),
                    user == null ? "Audius" : user.optString("name", "Audius")));
        }
        return tracks;
    }
}
