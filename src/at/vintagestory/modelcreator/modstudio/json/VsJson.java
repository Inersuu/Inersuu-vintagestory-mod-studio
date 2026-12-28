package at.vintagestory.modelcreator.modstudio.json;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.Strictness;
import com.google.gson.stream.JsonReader;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * Lossless Vintage Story JSON utilities supporting lenient syntax (comments, trailing commas)
 * while preserving unknown mod attributes and *ByType keys during round-trip edits.
 */
public final class VsJson {

    private static final Gson PRETTY_GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    private VsJson() {
    }

    public static JsonElement parse(String text) {
        if (text == null || text.isBlank()) {
            return new JsonObject();
        }
        String sanitized = stripCommentsAndTrailingCommas(text);
        JsonReader reader = new JsonReader(new StringReader(sanitized));
        reader.setStrictness(Strictness.LENIENT);
        return JsonParser.parseReader(reader);
    }

    /**
     * Sanitizes Vintage Story JSONC/JSON5-style input (// comments, /* block comments * /,
     * and trailing commas before } or ]) without touching content inside string literals.
     */
    public static String stripCommentsAndTrailingCommas(String input) {
        // Pass 1: strip // and /* */ comments outside string literals
        StringBuilder noComments = new StringBuilder(input.length());
        boolean inString = false;
        boolean escaped = false;
        int n = input.length();
        for (int i = 0; i < n; i++) {
            char c = input.charAt(i);
            if (inString) {
                noComments.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else {
                if (c == '"') {
                    inString = true;
                    noComments.append(c);
                } else if (c == '/' && i + 1 < n && input.charAt(i + 1) == '/') {
                    i += 2;
                    while (i < n && input.charAt(i) != '\n' && input.charAt(i) != '\r') {
                        i++;
                    }
                    if (i < n) noComments.append(input.charAt(i));
                } else if (c == '/' && i + 1 < n && input.charAt(i + 1) == '*') {
                    i += 2;
                    while (i + 1 < n && !(input.charAt(i) == '*' && input.charAt(i + 1) == '/')) {
                        i++;
                    }
                    i++;
                } else {
                    noComments.append(c);
                }
            }
        }

        // Pass 2: remove trailing commas before } or ] outside string literals
        String s = noComments.toString();
        StringBuilder out = new StringBuilder(s.length());
        inString = false;
        escaped = false;
        int len = s.length();
        for (int i = 0; i < len; i++) {
            char c = s.charAt(i);
            if (inString) {
                out.append(c);
                if (escaped) {
                    escaped = false;
                } else if (c == '\\') {
                    escaped = true;
                } else if (c == '"') {
                    inString = false;
                }
            } else {
                if (c == '"') {
                    inString = true;
                    out.append(c);
                } else if (c == ',') {
                    int j = i + 1;
                    while (j < len && Character.isWhitespace(s.charAt(j))) {
                        j++;
                    }
                    if (j < len && (s.charAt(j) == '}' || s.charAt(j) == ']')) {
                        // skip trailing comma
                        continue;
                    }
                    out.append(c);
                } else {
                    out.append(c);
                }
            }
        }
        return out.toString();
    }

    public static JsonObject parseObject(String text) {
        JsonElement el = parse(text);
        if (el == null || el.isJsonNull()) {
            return new JsonObject();
        }
        if (!el.isJsonObject()) {
            throw new IllegalArgumentException("Expected JSON object at root");
        }
        return el.getAsJsonObject();
    }

    public static JsonElement read(Path path) throws IOException {
        return parse(Files.readString(path, StandardCharsets.UTF_8));
    }

    public static JsonObject readObject(Path path) throws IOException {
        JsonElement el = read(path);
        if (el == null || el.isJsonNull()) {
            return new JsonObject();
        }
        if (!el.isJsonObject()) {
            throw new IOException("Expected JSON object in " + path);
        }
        return el.getAsJsonObject();
    }

    public static void write(Path path, JsonElement element) throws IOException {
        Path parent = path.getParent();
        if (parent != null) {
            Files.createDirectories(parent);
        }
        Files.writeString(path, formatPretty(element) + System.lineSeparator(), StandardCharsets.UTF_8);
    }

    public static String formatPretty(JsonElement element) {
        return PRETTY_GSON.toJson(element);
    }

    public static String getString(JsonObject obj, String key, String fallback) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return fallback;
        }
        return obj.get(key).getAsString();
    }

    public static void setOrRemoveString(JsonObject obj, String key, String value) {
        if (value == null || value.isBlank()) {
            obj.remove(key);
        } else {
            obj.addProperty(key, value.trim());
        }
    }

    public static Integer getInt(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            return obj.get(key).getAsInt();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static int getInt(JsonObject obj, String key, int fallback) {
        Integer v = getInt(obj, key);
        return v != null ? v : fallback;
    }

    public static Double getDouble(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        try {
            return obj.get(key).getAsDouble();
        } catch (NumberFormatException e) {
            return null;
        }
    }

    public static double getDouble(JsonObject obj, String key, double fallback) {
        Double v = getDouble(obj, key);
        return v != null ? v : fallback;
    }

    public static Boolean getBoolean(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonPrimitive()) {
            return null;
        }
        return obj.get(key).getAsBoolean();
    }

    public static boolean getBoolean(JsonObject obj, String key, boolean fallback) {
        Boolean v = getBoolean(obj, key);
        return v != null ? v : fallback;
    }

    public static JsonObject getObject(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonObject()) {
            return null;
        }
        return obj.getAsJsonObject(key);
    }

    public static JsonObject getOrCreateObject(JsonObject obj, String key) {
        JsonObject existing = getObject(obj, key);
        if (existing != null) {
            return existing;
        }
        JsonObject created = new JsonObject();
        obj.add(key, created);
        return created;
    }

    public static JsonArray getArray(JsonObject obj, String key) {
        if (obj == null || !obj.has(key) || !obj.get(key).isJsonArray()) {
            return null;
        }
        return obj.getAsJsonArray(key);
    }

    public static List<String> getStringList(JsonObject obj, String key) {
        List<String> out = new ArrayList<>();
        JsonArray arr = getArray(obj, key);
        if (arr != null) {
            for (JsonElement el : arr) {
                if (el.isJsonPrimitive()) {
                    out.add(el.getAsString());
                }
            }
        }
        return out;
    }

    public static void setStringList(JsonObject obj, String key, List<String> values) {
        if (values == null || values.isEmpty()) {
            obj.remove(key);
            return;
        }
        JsonArray arr = new JsonArray();
        for (String v : values) {
            if (v != null && !v.isBlank()) {
                arr.add(v.trim());
            }
        }
        if (arr.isEmpty()) {
            obj.remove(key);
        } else {
            obj.add(key, arr);
        }
    }

    public static void removeIfEmpty(JsonObject parent, String key) {
        JsonObject child = getObject(parent, key);
        if (child != null && child.isEmpty()) {
            parent.remove(key);
        }
    }

    public static double round3(double v) {
        return Math.round(v * 1000.0) / 1000.0;
    }
}
