package com.aquip.playertagger.client;

import com.aquip.playertagger.client.config.TaggerConfig;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns a public Google Sheets link into a map of {@code lowercase IGN -> display text}.
 *
 * <p>It uses Google's "gviz" CSV endpoint
 * ({@code .../gviz/tq?tqx=out:csv}), which requires no API key as long as the
 * sheet is shared so that anyone with the link can view it.
 *
 * <p>Deliberately written against Java 8 APIs (no records, no {@code java.net.http})
 * so the same source compiles for every supported Minecraft version down to 1.16.
 */
public final class SheetFetcher {
    private static final Pattern SHEET_ID = Pattern.compile("/spreadsheets/d/([a-zA-Z0-9-_]+)");
    private static final Pattern GID = Pattern.compile("[#&?]gid=([0-9]+)");

    // Gson 2.8.0 (shipped with MC 1.16) lacks JsonParser.parseString, so keep an instance.
    @SuppressWarnings("deprecation")
    private static final JsonParser PARSER = new JsonParser();

    private SheetFetcher() {
    }

    /**
     * Result of a fetch: the full table (keyed by lowercase IGN, with every cell of
     * the range preserved so the display column can be cycled offline), the header
     * (top row of the range, one cell per column), the number of columns, a fatal
     * error message, or a non-fatal {@code warning} (e.g. the colour fetch failed but
     * the text loaded fine).
     */
    public static final class Result {
        private final Map<String, List<String>> rows;
        private final List<String> header;
        private final int columnCount;
        private final String error;
        private final String warning;

        public Result(Map<String, List<String>> rows, List<String> header, int columnCount,
                      String error, String warning) {
            this.rows = rows;
            this.header = header;
            this.columnCount = columnCount;
            this.error = error;
            this.warning = warning;
        }

        public Map<String, List<String>> rows() {
            return rows;
        }

        public List<String> header() {
            return header;
        }

        public int columnCount() {
            return columnCount;
        }

        public String error() {
            return error;
        }

        public String warning() {
            return warning;
        }

        public boolean ok() {
            return error == null;
        }

        public static Result error(String message) {
            return new Result(Collections.<String, List<String>>emptyMap(),
                    Collections.<String>emptyList(), 0, message, null);
        }
    }

    /** Plain HTTP response: status code plus body text (body may be null on connect failure). */
    private static final class Response {
        final int status;
        final String body;

        Response(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    public static Result fetch(TaggerConfig config) {
        String id = extract(SHEET_ID, config.sheetUrl, 1);
        if (id == null) {
            return Result.error("Could not find a spreadsheet ID in that link.");
        }

        int ignIndex = columnToIndex(config.ignColumn);
        if (ignIndex < 0) {
            return Result.error("IGN column must be a letter like A, B, C.");
        }

        // Columns are entered as absolute spreadsheet letters; the CSV the gviz
        // endpoint returns starts at the range's first column, so shift accordingly.
        int rangeStart = rangeStartColumnIndex(config.range);
        int ignCol = ignIndex - rangeStart;
        if (ignCol < 0) {
            return Result.error("IGN column falls outside the given range.");
        }

        String url = buildCsvUrl(id, config);
        String body;
        try {
            Response response = request(url);
            if (response.status != 200) {
                return Result.error("Sheet returned HTTP " + response.status
                        + ". Is it shared as 'anyone with the link can view'?");
            }
            body = response.body;
        } catch (Exception e) {
            return Result.error("Failed to reach Google Sheets: " + e.getMessage());
        }

        // Store every cell of the range (colourised) so any column can later be the
        // active display column without re-fetching.
        List<List<String>> parsed = parseCsv(body);

        // The header is the top row of the range, one colourised cell per column, letting
        // the active column be announced by name instead of letter. Prefer gviz's typed
        // column labels: numeric/date columns drop their header text from the headerless
        // CSV (the text can't sit in a number cell), but the label keeps it. Fall back to
        // the CSV's top row if the label lookup is unavailable.
        List<String> header = new ArrayList<String>(fetchHeader(id, config));
        if (header.isEmpty() && !parsed.isEmpty()) {
            List<String> rawHeader = parsed.get(0);
            for (String cell : rawHeader) {
                header.add(colorize(cell.trim()));
            }
        }

        // When an API key is configured, read each cell's font colour from the Sheets API
        // (gviz exposes only text). Colours come back as a row/column-aligned grid of
        // per-cell colour info — one code for uniformly coloured cells, plus one code per
        // text-format run for cells mixing several colours — woven into each cell's text
        // as legacy § codes so the existing string pipeline renders them.
        boolean hasKey = config.apiKey != null && !config.apiKey.trim().isEmpty();
        CellColor[][] colors = hasKey ? fetchColors(id, config) : new CellColor[0][];

        // Fold the header row's font colours into the header labels.
        if (colors.length > 0) {
            for (int c = 0; c < header.size(); c++) {
                header.set(c, applyColors(cellColorAt(colors, 0, c), header.get(c), 0));
            }
        }

        Map<String, List<String>> rows = new HashMap<String, List<String>>();
        int columnCount = header.size();
        for (int r = 0; r < parsed.size(); r++) {
            List<String> raw = parsed.get(r);
            if (raw.size() <= ignCol) {
                continue;
            }
            String ign = raw.get(ignCol).trim();
            if (ign.isEmpty()) {
                continue;
            }
            List<String> cells = new ArrayList<String>(raw.size());
            for (int c = 0; c < raw.size(); c++) {
                String cell = raw.get(c);
                // Run indices from the Sheets API refer to the untrimmed cell text, so
                // count what trim() strips off the front to keep them aligned.
                int lead = 0;
                while (lead < cell.length() && cell.charAt(lead) <= ' ') {
                    lead++;
                }
                cells.add(applyColors(cellColorAt(colors, r, c), colorize(cell.trim()), lead));
            }
            columnCount = Math.max(columnCount, cells.size());
            rows.put(ign.toLowerCase(Locale.ROOT), cells);
        }

        // A configured key that yields no colour grid means the Sheets API rejected the
        // request (bad key, sheet not shared, API not enabled) — flag it so colours don't
        // just silently go missing. A populated sheet with no coloured cells still returns
        // a non-empty grid, so this only fires on an actual failure.
        String warning = null;
        if (hasKey && colors.length == 0) {
            warning = "Couldn't read cell colours — check the Sheets API key.";
        }
        return new Result(rows, header, columnCount, null, warning);
    }

    private static String buildCsvUrl(String id, TaggerConfig config) {
        return buildUrl(id, config, "csv", true);
    }

    /**
     * Builds a gviz query URL for the configured sheet/range.
     *
     * @param out        gviz output format ({@code csv} or {@code json}).
     * @param headerless when {@code true}, appends {@code headers=0} so gviz returns every
     *                   row as data (used for the CSV that feeds the IGN map). When
     *                   {@code false}, appends {@code headers=1} so exactly the top row
     *                   becomes the column labels (used for the JSON header lookup).
     *                   Never left to gviz's auto-detection: on an all-text sheet it can't
     *                   tell header from data and folds EVERY row into the label, turning
     *                   the header into the whole column's text.
     */
    private static String buildUrl(String id, TaggerConfig config, String out, boolean headerless) {
        StringBuilder url = new StringBuilder("https://docs.google.com/spreadsheets/d/")
                .append(id)
                .append("/gviz/tq?tqx=out:").append(out)
                .append("&headers=").append(headerless ? "0" : "1");

        String gid = extract(GID, config.sheetUrl, 1);
        String range = config.range == null ? "" : config.range.trim();
        if (range.contains("!")) {
            // "Sheet1!A1:C100" -> sheet name + cell range, which gviz takes separately.
            int bang = range.indexOf('!');
            String sheetName = range.substring(0, bang).replace("'", "");
            String cells = range.substring(bang + 1);
            url.append("&sheet=").append(enc(sheetName));
            if (!cells.isEmpty()) {
                url.append("&range=").append(enc(cells));
            }
        } else {
            if (gid != null) {
                url.append("&gid=").append(gid);
            }
            if (!range.isEmpty()) {
                url.append("&range=").append(enc(range));
            }
        }
        return url.toString();
    }

    /**
     * Fetches the range's header text from gviz's typed column labels. Unlike the
     * headerless CSV, these survive for numeric/date columns. Returns one colourised
     * label per column (aligned with the CSV's columns, i.e. starting at the range's
     * first column), or an empty list if the lookup fails for any reason.
     */
    private static List<String> fetchHeader(String id, TaggerConfig config) {
        try {
            Response response = request(buildUrl(id, config, "json", false));
            if (response.status != 200) {
                return Collections.emptyList();
            }
            // gviz wraps the JSON in "/*O_o*/google.visualization.Query.setResponse(...);".
            String raw = response.body;
            int open = raw.indexOf('(');
            int close = raw.lastIndexOf(')');
            if (open < 0 || close <= open) {
                return Collections.emptyList();
            }
            JsonObject root = PARSER.parse(raw.substring(open + 1, close)).getAsJsonObject();
            JsonArray cols = root.getAsJsonObject("table").getAsJsonArray("cols");
            List<String> header = new ArrayList<String>(cols.size());
            for (JsonElement col : cols) {
                JsonElement label = col.getAsJsonObject().get("label");
                String text = label == null || label.isJsonNull() ? "" : label.getAsString();
                header.add(colorize(text.trim()));
            }
            return header;
        } catch (Exception e) {
            return Collections.emptyList();
        }
    }

    /** Foreground RGB of each legacy formatting colour, indexed by its code in {@link #PALETTE_CODE}. */
    private static final int[] PALETTE_RGB = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF
    };
    private static final char[] PALETTE_CODE = {
            '0', '1', '2', '3', '4', '5', '6', '7', '8', '9', 'a', 'b', 'c', 'd', 'e', 'f'
    };

    /**
     * A cell's font colours: {@code code} is the uniform cell-level colour code ("" when
     * default/black). Cells mixing several colours also carry one entry per text-format
     * run — the character index the run starts at, and the run's colour code ("" meaning
     * the sheet's default colour).
     */
    private static final class CellColor {
        static final CellColor NONE = new CellColor("", null, null);

        final String code;
        final int[] runStarts;
        final String[] runCodes;

        CellColor(String code, int[] runStarts, String[] runCodes) {
            this.code = code;
            this.runStarts = runStarts;
            this.runCodes = runCodes;
        }
    }

    /**
     * Reads each cell's font colours for the configured range via the Sheets API and returns
     * a row/column-aligned grid (range-relative, matching the gviz CSV) of per-cell colour
     * info, or an empty grid on any failure so the load still succeeds without colours.
     */
    private static CellColor[][] fetchColors(String id, TaggerConfig config) {
        try {
            String range = config.range == null ? "" : config.range.trim();
            String sheetName;
            String cellRange;
            int bang = range.indexOf('!');
            if (bang >= 0) {
                sheetName = range.substring(0, bang).replace("'", "");
                cellRange = range.substring(bang + 1);
            } else {
                sheetName = resolveSheetName(id, config);
                cellRange = range;
                if (sheetName == null) {
                    return new CellColor[0][];
                }
            }
            // The Sheets API addresses cells by sheet name, not gid, so the range is rebuilt
            // as "<sheet>!<cells>" (or just the sheet name for a whole-sheet read).
            String a1 = cellRange.isEmpty() ? sheetName : sheetName + "!" + cellRange;
            String url = "https://sheets.googleapis.com/v4/spreadsheets/" + enc(id)
                    + "?ranges=" + enc(a1)
                    + "&fields=" + enc("sheets.data.rowData.values(effectiveFormat.textFormat.foregroundColor,"
                            + "textFormatRuns(startIndex,format.foregroundColor))")
                    + "&key=" + enc(config.apiKey.trim());
            String body = httpGet(url);
            if (body == null) {
                return new CellColor[0][];
            }
            JsonObject root = PARSER.parse(body).getAsJsonObject();
            JsonArray sheets = root.getAsJsonArray("sheets");
            if (sheets == null || sheets.size() == 0) {
                return new CellColor[0][];
            }
            JsonArray data = sheets.get(0).getAsJsonObject().getAsJsonArray("data");
            if (data == null || data.size() == 0) {
                return new CellColor[0][];
            }
            JsonArray rowData = data.get(0).getAsJsonObject().getAsJsonArray("rowData");
            if (rowData == null) {
                return new CellColor[0][];
            }
            CellColor[][] colors = new CellColor[rowData.size()][];
            for (int r = 0; r < rowData.size(); r++) {
                JsonArray values = rowData.get(r).getAsJsonObject().getAsJsonArray("values");
                if (values == null) {
                    colors[r] = new CellColor[0];
                    continue;
                }
                CellColor[] rowColors = new CellColor[values.size()];
                for (int c = 0; c < values.size(); c++) {
                    rowColors[c] = cellColorFor(values.get(c).getAsJsonObject());
                }
                colors[r] = rowColors;
            }
            return colors;
        } catch (Exception e) {
            return new CellColor[0][];
        }
    }

    /** Reads a cell's colour info: its uniform font colour plus any per-run colours. */
    private static CellColor cellColorFor(JsonObject value) {
        try {
            String code = colorCodeFor(value);
            JsonArray runs = value.getAsJsonArray("textFormatRuns");
            if (runs == null || runs.size() == 0) {
                return code.isEmpty() ? CellColor.NONE : new CellColor(code, null, null);
            }
            int[] starts = new int[runs.size()];
            String[] codes = new String[runs.size()];
            for (int i = 0; i < runs.size(); i++) {
                JsonObject run = runs.get(i).getAsJsonObject();
                starts[i] = run.has("startIndex") ? run.get("startIndex").getAsInt() : 0;
                JsonObject format = run.getAsJsonObject("format");
                JsonObject fg = format == null ? null : format.getAsJsonObject("foregroundColor");
                // A run without its own colour shows the cell-level colour in the sheet.
                codes[i] = fg == null ? code : codeForForeground(fg);
            }
            return new CellColor(code, starts, codes);
        } catch (Exception e) {
            return CellColor.NONE;
        }
    }

    /**
     * Weaves a cell's colours into its (trimmed, colourised) text. Uniformly coloured
     * cells get their single colour code prepended. Cells with per-run formatting get a
     * code spliced in where each run starts; runs in the sheet's default colour splice a
     * reset ({@code §r}) instead, which {@link com.aquip.playertagger.client.TagManager}
     * turns back into the tag's own default colour at display time. {@code trimOffset}
     * is the number of characters trimmed off the front of the raw cell text — run
     * indices refer to the untrimmed text, so they are shifted by it and clamped so a
     * mismatched length can never throw.
     */
    private static String applyColors(CellColor color, String text, int trimOffset) {
        if (color.runStarts == null) {
            return color.code + text;
        }
        StringBuilder out = new StringBuilder(text.length() + color.runStarts.length * 2);
        int pos = 0;
        for (int i = 0; i < color.runStarts.length; i++) {
            int at = Math.min(Math.max(color.runStarts[i] - trimOffset, 0), text.length());
            if (at > pos) {
                out.append(text, pos, at);
                pos = at;
            }
            String code = color.runCodes[i];
            if (!code.isEmpty()) {
                out.append(code);
            } else if (out.length() > 0) {
                // Back to the sheet default mid-text; a leading default run needs nothing.
                out.append("§r");
            }
        }
        out.append(text, pos, text.length());
        return out.toString();
    }

    /** Resolves the title of the sheet referenced by the URL's gid (or the first sheet). */
    private static String resolveSheetName(String id, TaggerConfig config) {
        try {
            String url = "https://sheets.googleapis.com/v4/spreadsheets/" + enc(id)
                    + "?fields=" + enc("sheets.properties(sheetId,title)")
                    + "&key=" + enc(config.apiKey.trim());
            String body = httpGet(url);
            if (body == null) {
                return null;
            }
            JsonObject root = PARSER.parse(body).getAsJsonObject();
            JsonArray sheets = root.getAsJsonArray("sheets");
            if (sheets == null || sheets.size() == 0) {
                return null;
            }
            String gid = extract(GID, config.sheetUrl, 1);
            long targetGid = gid == null ? 0L : Long.parseLong(gid);
            String firstTitle = null;
            for (JsonElement el : sheets) {
                JsonObject props = el.getAsJsonObject().getAsJsonObject("properties");
                if (props == null) {
                    continue;
                }
                String title = props.has("title") ? props.get("title").getAsString() : null;
                if (firstTitle == null) {
                    firstTitle = title;
                }
                if (props.has("sheetId") && props.get("sheetId").getAsLong() == targetGid) {
                    return title;
                }
            }
            return firstTitle;
        } catch (Exception e) {
            return null;
        }
    }

    /** Maps a cell's effective foreground colour to the nearest legacy § code, or "" if none/black. */
    private static String colorCodeFor(JsonObject value) {
        try {
            JsonObject ef = value.getAsJsonObject("effectiveFormat");
            if (ef == null) {
                return "";
            }
            JsonObject tf = ef.getAsJsonObject("textFormat");
            if (tf == null) {
                return "";
            }
            JsonObject fg = tf.getAsJsonObject("foregroundColor");
            if (fg == null) {
                return "";
            }
            return codeForForeground(fg);
        } catch (Exception e) {
            return "";
        }
    }

    /** Maps a foregroundColor JSON object (RGB components 0..1, absent = 0) to the nearest § code. */
    private static String codeForForeground(JsonObject fg) {
        double r = fg.has("red") ? fg.get("red").getAsDouble() : 0.0;
        double g = fg.has("green") ? fg.get("green").getAsDouble() : 0.0;
        double b = fg.has("blue") ? fg.get("blue").getAsDouble() : 0.0;
        return nearestColorCode(r, g, b);
    }

    /**
     * Nearest legacy § colour code to an RGB triple (components 0..1). Black is treated as
     * "no colour" (returns ""), since it's the default for unformatted cells and is unreadable
     * on a nametag anyway.
     */
    private static String nearestColorCode(double r, double g, double b) {
        int ri = (int) Math.round(r * 255), gi = (int) Math.round(g * 255), bi = (int) Math.round(b * 255);
        int best = 0;
        long bestDist = Long.MAX_VALUE;
        for (int i = 0; i < PALETTE_RGB.length; i++) {
            int pr = (PALETTE_RGB[i] >> 16) & 0xFF;
            int pg = (PALETTE_RGB[i] >> 8) & 0xFF;
            int pb = PALETTE_RGB[i] & 0xFF;
            long d = (long) (ri - pr) * (ri - pr) + (long) (gi - pg) * (gi - pg) + (long) (bi - pb) * (bi - pb);
            if (d < bestDist) {
                bestDist = d;
                best = i;
            }
        }
        return best == 0 ? "" : "§" + PALETTE_CODE[best];
    }

    /** Safe lookup into a possibly-jagged colour grid; returns {@link CellColor#NONE} when out of bounds or null. */
    private static CellColor cellColorAt(CellColor[][] colors, int r, int c) {
        if (r >= 0 && r < colors.length && colors[r] != null && c >= 0 && c < colors[r].length
                && colors[r][c] != null) {
            return colors[r][c];
        }
        return CellColor.NONE;
    }

    /** Plain HTTP GET returning the body on 200, or {@code null} on any non-200 / failure. */
    private static String httpGet(String url) {
        try {
            Response response = request(url);
            return response.status == 200 ? response.body : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Performs a GET with {@link HttpURLConnection} (available on Java 8, unlike
     * {@code java.net.http}) and returns status + UTF-8 body. Follows redirects.
     */
    private static Response request(String url) throws Exception {
        HttpURLConnection conn = (HttpURLConnection) new URL(url).openConnection();
        conn.setConnectTimeout(15000);
        conn.setReadTimeout(20000);
        conn.setInstanceFollowRedirects(true);
        conn.setRequestProperty("User-Agent", "Playertagger/1.0");
        conn.setRequestMethod("GET");
        int status = conn.getResponseCode();
        InputStream in = status >= 200 && status < 400 ? conn.getInputStream() : conn.getErrorStream();
        String body = "";
        if (in != null) {
            try {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buffer = new byte[8192];
                int read;
                while ((read = in.read(buffer)) >= 0) {
                    out.write(buffer, 0, read);
                }
                body = new String(out.toByteArray(), java.nio.charset.StandardCharsets.UTF_8);
            } finally {
                in.close();
            }
        }
        conn.disconnect();
        return new Response(status, body);
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s, "UTF-8");
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e); // UTF-8 is always present.
        }
    }

    /** Translates ampersand colour codes (e.g. {@code &c}) into Minecraft's section sign. */
    private static String colorize(String s) {
        StringBuilder out = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '&' && i + 1 < s.length()
                    && "0123456789abcdefklmnorABCDEFKLMNOR".indexOf(s.charAt(i + 1)) >= 0) {
                out.append('§');
            } else {
                out.append(c);
            }
        }
        return out.toString();
    }

    private static String extract(Pattern pattern, String input, int group) {
        if (input == null) {
            return null;
        }
        Matcher m = pattern.matcher(input);
        return m.find() ? m.group(group) : null;
    }

    /** Converts a column letter ("A", "B", "AA") to a 0-based index, or -1 if invalid. */
    static int columnToIndex(String column) {
        if (column == null) {
            return -1;
        }
        String c = column.trim().toUpperCase(Locale.ROOT);
        if (c.isEmpty()) {
            return -1;
        }
        int index = 0;
        for (int i = 0; i < c.length(); i++) {
            char ch = c.charAt(i);
            if (ch < 'A' || ch > 'Z') {
                return -1;
            }
            index = index * 26 + (ch - 'A' + 1);
        }
        return index - 1;
    }

    /** Converts a 0-based column index back to a spreadsheet letter ("A", "B", "AA"). */
    static String indexToColumn(int index) {
        if (index < 0) {
            return "A";
        }
        StringBuilder out = new StringBuilder();
        int n = index + 1;
        while (n > 0) {
            int rem = (n - 1) % 26;
            out.insert(0, (char) ('A' + rem));
            n = (n - 1) / 26;
        }
        return out.toString();
    }

    /** First column index covered by an A1 range, defaulting to 0 (column A). */
    static int rangeStartColumnIndex(String range) {
        if (range == null) {
            return 0;
        }
        String r = range.trim();
        int bang = r.indexOf('!');
        if (bang >= 0) {
            r = r.substring(bang + 1);
        }
        int colon = r.indexOf(':');
        if (colon >= 0) {
            r = r.substring(0, colon);
        }
        StringBuilder letters = new StringBuilder();
        for (int i = 0; i < r.length(); i++) {
            char ch = r.charAt(i);
            if (Character.isLetter(ch)) {
                letters.append(ch);
            } else {
                break;
            }
        }
        if (letters.length() == 0) {
            return 0;
        }
        int idx = columnToIndex(letters.toString());
        return idx < 0 ? 0 : idx;
    }

    /** Minimal RFC-4180-ish CSV parser handling quoted fields, escaped quotes and newlines. */
    static List<List<String>> parseCsv(String text) {
        List<List<String>> rows = new ArrayList<List<String>>();
        List<String> current = new ArrayList<String>();
        StringBuilder field = new StringBuilder();
        boolean inQuotes = false;

        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inQuotes) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        field.append('"');
                        i++;
                    } else {
                        inQuotes = false;
                    }
                } else {
                    field.append(c);
                }
            } else {
                switch (c) {
                    case '"':
                        inQuotes = true;
                        break;
                    case ',':
                        current.add(field.toString());
                        field.setLength(0);
                        break;
                    case '\r':
                        // ignore, handled by \n
                        break;
                    case '\n':
                        current.add(field.toString());
                        field.setLength(0);
                        rows.add(current);
                        current = new ArrayList<String>();
                        break;
                    default:
                        field.append(c);
                        break;
                }
            }
        }
        if (field.length() > 0 || !current.isEmpty()) {
            current.add(field.toString());
            rows.add(current);
        }
        return rows;
    }
}
