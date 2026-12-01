
package chatty.util.history;

import chatty.util.irc.MsgTags;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.DirectoryStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.TreeMap;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

/**
 * Stores chat messages and Channel Points redemptions of channels locally, so
 * they can be shown again as history when joining the channel later (e.g.
 * after restarting Chatty).
 *
 * Everything is kept, in a directory per channel, with files for messages and
 * for redemptions (and their status updates) that are only appended to (one
 * JSON object per line). A new file is started once a file contains a certain
 * number of lines ("messages.000001.jsonl", "messages.000002.jsonl" etc.).
 * When getting the history only the end of the newest files is read, so the
 * amount of stored history doesn't matter for that.
 *
 * @author tduva
 */
public class LocalHistory {

    private static final Logger LOGGER = Logger.getLogger(LocalHistory.class.getName());

    /**
     * Lines per file before a new file is started.
     */
    private static final int MAX_LINES_PER_FILE = 50000;
    private static final long FLUSH_DELAY = 5*1000L;
    private static final int READ_CHUNK = 64*1024;
    private static final Pattern VALID_STREAM = Pattern.compile("[a-z0-9_]+");
    private static final Pattern FILE_NAME = Pattern.compile("(messages|points)\\.(\\d+)\\.jsonl");

    private static final String MESSAGES = "messages";
    private static final String POINTS = "points";

    public enum Type {
        MESSAGE("m"), POINTS("p");

        private final String id;

        Type(String id) {
            this.id = id;
        }

        private static Type fromId(String id) {
            for (Type type : values()) {
                if (type.id.equals(id)) {
                    return type;
                }
            }
            return null;
        }
    }

    /**
     * Type id of a line containing the status update of a redemption.
     */
    private static final String STATUS = "s";

    public static class Entry {

        public final Type type;
        public final long time;
        public final String user;

        /**
         * The chat message, or the info text for a redemption.
         */
        public final String text;

        /**
         * The message attached to a redemption (may be null).
         */
        public final String message;
        public final boolean action;

        /**
         * The redemption id (may be null).
         */
        public final String id;
        private final String tags;
        private String status;

        private Entry(Type type, long time, String user, String text,
                      String message, boolean action, String id, String tags) {
            this.type = type;
            this.time = time;
            this.user = user;
            this.text = text;
            this.message = message;
            this.action = action;
            this.id = id;
            this.tags = tags;
        }

        /**
         * The tags, with the historic timestamp added.
         *
         * @return
         */
        public MsgTags getTags() {
            return MsgTags.merge(MsgTags.parse(tags),
                    MsgTags.create("historic-timestamp", String.valueOf(time)));
        }

        /**
         * The redemption status (e.g. "fulfilled"), may be null.
         *
         * @return
         */
        public String getStatus() {
            return status;
        }

        private String toJSON() {
            JSONObject o = new JSONObject();
            o.put("type", type.id);
            o.put("t", time);
            o.put("u", user);
            o.put("x", text);
            if (message != null) {
                o.put("m", message);
            }
            if (action) {
                o.put("a", true);
            }
            if (id != null) {
                o.put("id", id);
            }
            if (!tags.isEmpty()) {
                o.put("g", tags);
            }
            return o.toJSONString();
        }

        private static Entry fromJSON(JSONObject o) {
            Type type = Type.fromId((String) o.get("type"));
            Object time = o.get("t");
            String user = (String) o.get("u");
            String text = (String) o.get("x");
            if (type == null || !(time instanceof Number) || user == null || text == null) {
                return null;
            }
            String tags = (String) o.get("g");
            return new Entry(type, ((Number) time).longValue(), user, text,
                    (String) o.get("m"), Boolean.TRUE.equals(o.get("a")),
                    (String) o.get("id"), tags != null ? tags : "");
        }

    }

    /**
     * The file currently being written to, for one kind of file of a channel.
     */
    private static class Output {

        private final Path channelDir;
        private final String kind;
        private int index;
        private int lines;
        private BufferedWriter writer;

        Output(Path channelDir, String kind) {
            this.channelDir = channelDir;
            this.kind = kind;
        }

        Path getFile() {
            return getFileFor(channelDir, kind, index);
        }
    }

    private final Path dir;

    /**
     * Key is "stream/kind".
     */
    private final Map<String, Output> outputs = new HashMap<>();
    private final Set<String> failed = new HashSet<>();
    private final Timer timer = new Timer("LocalHistory", true);
    private boolean flushScheduled;

    /**
     *
     * @param dir The directory to store the files in (a sub directory is
     * created for each channel)
     */
    public LocalHistory(Path dir) {
        this.dir = dir;
    }

    //==========================
    // Add
    //==========================

    public synchronized void addMessage(String stream, String user, String text,
                                        boolean action, MsgTags tags) {
        append(stream, MESSAGES, new Entry(Type.MESSAGE, System.currentTimeMillis(),
                user, text, null, action, null, tagsToString(tags)).toJSON());
    }

    public synchronized void addPoints(String stream, String user, String text,
                                       String message, MsgTags tags, String id) {
        append(stream, POINTS, new Entry(Type.POINTS, System.currentTimeMillis(),
                user, text, message, false, id, tagsToString(tags)).toJSON());
    }

    /**
     * Store the status of a redemption, which is applied to the redemption
     * when getting the history.
     *
     * @param stream
     * @param id The redemption id
     * @param status The status (e.g. "fulfilled")
     */
    public synchronized void setPointsStatus(String stream, String id, String status) {
        JSONObject o = new JSONObject();
        o.put("type", STATUS);
        o.put("t", System.currentTimeMillis());
        o.put("id", id);
        o.put("s", status);
        append(stream, POINTS, o.toJSONString());
    }

    private Path getChannelDir(String stream) {
        if (stream == null || !VALID_STREAM.matcher(stream).matches()) {
            return null;
        }
        return dir.resolve(stream);
    }

    private static Path getFileFor(Path channelDir, String kind, int index) {
        return channelDir.resolve(String.format("%s.%06d.jsonl", kind, index));
    }

    /**
     * Get the existing files of the given kind.
     *
     * @param channelDir
     * @param kind
     * @return Index to file, sorted by index
     */
    private static TreeMap<Integer, Path> getFiles(Path channelDir, String kind) {
        TreeMap<Integer, Path> result = new TreeMap<>();
        if (channelDir == null || !Files.isDirectory(channelDir)) {
            return result;
        }
        try (DirectoryStream<Path> stream = Files.newDirectoryStream(channelDir)) {
            for (Path file : stream) {
                Matcher m = FILE_NAME.matcher(file.getFileName().toString());
                if (m.matches() && m.group(1).equals(kind)) {
                    result.put(Integer.parseInt(m.group(2)), file);
                }
            }
        }
        catch (IOException | NumberFormatException ex) {
            LOGGER.warning("[LocalHistory] Error listing "+channelDir+": "+ex);
        }
        return result;
    }

    private void append(String stream, String kind, String line) {
        Path channelDir = getChannelDir(stream);
        String key = stream+"/"+kind;
        if (channelDir == null || failed.contains(key)) {
            return;
        }
        Output output = outputs.get(key);
        try {
            if (output == null) {
                output = openOutput(channelDir, kind);
                outputs.put(key, output);
            }
            if (output.lines >= MAX_LINES_PER_FILE) {
                // Start a new file
                output.writer.close();
                output.index++;
                output.lines = 0;
                output.writer = newWriter(output.getFile());
            }
            output.writer.write(line);
            output.writer.write('\n');
            output.lines++;
            scheduleFlush();
        }
        catch (IOException ex) {
            // Don't try again for this during this session
            LOGGER.warning("[LocalHistory] Error writing "+key+": "+ex);
            failed.add(key);
            closeOutput(key);
        }
    }

    /**
     * Continue with the newest file of this kind, or start the first one.
     *
     * @param channelDir
     * @param kind
     * @return
     * @throws IOException
     */
    private static Output openOutput(Path channelDir, String kind) throws IOException {
        Files.createDirectories(channelDir);
        Output output = new Output(channelDir, kind);
        TreeMap<Integer, Path> files = getFiles(channelDir, kind);
        if (files.isEmpty()) {
            output.index = 1;
        }
        else {
            output.index = files.lastKey();
            output.lines = countLines(files.lastEntry().getValue());
        }
        output.writer = newWriter(output.getFile());
        if (!endsWithNewline(output.getFile())) {
            // Don't continue an incomplete line (e.g. after a crash)
            output.writer.write('\n');
        }
        return output;
    }
    
    private static boolean endsWithNewline(Path file) throws IOException {
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long length = raf.length();
            if (length == 0) {
                return true;
            }
            raf.seek(length - 1);
            return raf.read() == '\n';
        }
    }

    private static BufferedWriter newWriter(Path file) throws IOException {
        return Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND);
    }

    private static int countLines(Path file) throws IOException {
        int count = 0;
        try (InputStream in = Files.newInputStream(file)) {
            byte[] buffer = new byte[READ_CHUNK];
            int read;
            while ((read = in.read(buffer)) != -1) {
                for (int i = 0; i < read; i++) {
                    if (buffer[i] == '\n') {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    /**
     * Only keep the original tags, not ones added by Chatty (which may be only
     * valid during this session).
     *
     * @param tags
     * @return The tags string
     */
    private static String tagsToString(MsgTags tags) {
        if (tags == null) {
            return "";
        }
        StringBuilder b = new StringBuilder();
        // Values are escaped, so they can't contain ";"
        for (String part : tags.toTagsString().split(";")) {
            if (!part.isEmpty() && !part.startsWith("chatty-")
                    && !part.startsWith("historic-timestamp")) {
                if (b.length() > 0) {
                    b.append(";");
                }
                b.append(part);
            }
        }
        return b.toString();
    }

    //==========================
    // Get
    //==========================

    /**
     * Get the history of a channel, in chronological order. Includes the last
     * chat messages and the last redemptions (each up to the given limit).
     * Since redemptions are less frequent they may be older than the oldest
     * included chat message.
     *
     * @param stream
     * @param limit The maximum number of chat messages and of redemptions
     * @return The entries (never null)
     */
    public synchronized List<Entry> get(String stream, int limit) {
        List<Entry> result = new ArrayList<>();
        Path channelDir = getChannelDir(stream);
        if (channelDir == null || limit <= 0) {
            return result;
        }
        // In case something is still in the buffer
        flush(stream+"/"+MESSAGES);
        flush(stream+"/"+POINTS);

        JSONParser parser = new JSONParser();
        List<Entry> messages = new ArrayList<>();
        readLinesBackwards(channelDir, MESSAGES, line -> {
            Entry entry = parse(parser, line);
            if (entry != null && entry.type == Type.MESSAGE) {
                messages.add(entry);
            }
            return messages.size() < limit;
        });

        // Status updates are newer than the redemption, so they come first
        Map<String, String> statuses = new HashMap<>();
        List<Entry> points = new ArrayList<>();
        readLinesBackwards(channelDir, POINTS, line -> {
            try {
                JSONObject o = (JSONObject) parser.parse(line);
                if (STATUS.equals(o.get("type"))) {
                    String id = (String) o.get("id");
                    String status = (String) o.get("s");
                    if (id != null && status != null) {
                        // Newest status first
                        statuses.putIfAbsent(id, status);
                    }
                    return true;
                }
                Entry entry = Entry.fromJSON(o);
                if (entry != null && entry.type == Type.POINTS) {
                    if (entry.id != null) {
                        entry.status = statuses.get(entry.id);
                    }
                    points.add(entry);
                }
            }
            catch (Exception ex) {
                // Ignore invalid line (e.g. incomplete after a crash)
            }
            return points.size() < limit;
        });

        // Read newest first, so reverse to keep the file order for the same time
        Collections.reverse(messages);
        Collections.reverse(points);
        result.addAll(messages);
        result.addAll(points);
        // Stable sort, so entries with the same time keep their order
        result.sort((a, b) -> Long.compare(a.time, b.time));
        return result;
    }

    private static Entry parse(JSONParser parser, String line) {
        try {
            return Entry.fromJSON((JSONObject) parser.parse(line));
        }
        catch (Exception ex) {
            // Ignore invalid line (e.g. incomplete after a crash)
            return null;
        }
    }

    /**
     * Read the lines of the files of the given kind, starting with the last
     * line of the newest file.
     *
     * @param channelDir
     * @param kind
     * @param consumer Receives the non-empty lines, returns false to stop
     * reading
     */
    private static void readLinesBackwards(Path channelDir, String kind, Predicate<String> consumer) {
        for (Path file : getFiles(channelDir, kind).descendingMap().values()) {
            if (!readLinesBackwards(file, consumer)) {
                return;
            }
        }
    }

    /**
     * Read the lines of a file starting with the last one.
     *
     * @param file The file
     * @param consumer Receives the non-empty lines, returns false to stop
     * reading
     * @return false if the consumer stopped the reading
     */
    private static boolean readLinesBackwards(Path file, Predicate<String> consumer) {
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            long pos = raf.length();
            // Start of the line that continues in the part read before
            byte[] rest = new byte[0];
            while (pos > 0) {
                int size = (int) Math.min(READ_CHUNK, pos);
                pos -= size;
                byte[] data = new byte[size + rest.length];
                raf.seek(pos);
                raf.readFully(data, 0, size);
                System.arraycopy(rest, 0, data, size, rest.length);
                // Newline bytes can't be part of multi-byte UTF-8 characters
                int end = data.length;
                for (int i = data.length - 1; i >= 0; i--) {
                    if (data[i] == '\n') {
                        if (!acceptLine(data, i + 1, end, consumer)) {
                            return false;
                        }
                        end = i;
                    }
                }
                rest = Arrays.copyOfRange(data, 0, end);
            }
            return acceptLine(rest, 0, rest.length, consumer);
        }
        catch (IOException ex) {
            LOGGER.warning("[LocalHistory] Error reading "+file+": "+ex);
            return true;
        }
    }

    private static boolean acceptLine(byte[] data, int start, int end, Predicate<String> consumer) {
        String line = new String(data, start, end - start, StandardCharsets.UTF_8).trim();
        if (line.isEmpty()) {
            return true;
        }
        return consumer.test(line);
    }

    //==========================
    // Writing to files
    //==========================

    private void scheduleFlush() {
        if (!flushScheduled) {
            flushScheduled = true;
            timer.schedule(new TimerTask() {

                @Override
                public void run() {
                    flushAll();
                }
            }, FLUSH_DELAY);
        }
    }

    private synchronized void flushAll() {
        flushScheduled = false;
        for (String key : new ArrayList<>(outputs.keySet())) {
            flush(key);
        }
    }

    private void flush(String key) {
        Output output = outputs.get(key);
        if (output != null) {
            try {
                output.writer.flush();
            }
            catch (IOException ex) {
                LOGGER.warning("[LocalHistory] Error writing "+key+": "+ex);
                failed.add(key);
                closeOutput(key);
            }
        }
    }

    private void closeOutput(String key) {
        Output output = outputs.remove(key);
        if (output != null && output.writer != null) {
            try {
                output.writer.close();
            }
            catch (IOException ex) {
                LOGGER.warning("[LocalHistory] Error closing "+key+": "+ex);
            }
        }
    }

    /**
     * Write everything of this channel to the files and close them (until
     * something is added again).
     *
     * @param stream
     */
    public synchronized void close(String stream) {
        closeOutput(stream+"/"+MESSAGES);
        closeOutput(stream+"/"+POINTS);
    }

    /**
     * Write everything to the files and close them (until something is added
     * again).
     */
    public synchronized void closeAll() {
        for (String key : new ArrayList<>(outputs.keySet())) {
            closeOutput(key);
        }
    }

}
