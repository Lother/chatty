
package chatty.util.history;

import chatty.util.irc.MsgTags;
import java.io.BufferedWriter;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.Timer;
import java.util.TimerTask;
import java.util.function.Predicate;
import java.util.logging.Logger;
import java.util.regex.Pattern;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

/**
 * Stores chat messages and Channel Points redemptions of channels locally, so
 * they can be shown again as history when joining the channel later (e.g.
 * after restarting Chatty).
 *
 * Everything is kept, in two files per channel that are only appended to
 * (one JSON object per line), one for messages and one for redemptions and
 * their status updates. When getting the history only the end of the files is
 * read, so the size of the files doesn't matter for that.
 *
 * @author tduva
 */
public class LocalHistory {

    private static final Logger LOGGER = Logger.getLogger(LocalHistory.class.getName());

    private static final long FLUSH_DELAY = 5*1000L;
    private static final int READ_CHUNK = 64*1024;
    private static final Pattern VALID_STREAM = Pattern.compile("[a-z0-9_]+");

    private static final String MESSAGES_FILE = ".messages.jsonl";
    private static final String POINTS_FILE = ".points.jsonl";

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

    private final Path dir;
    private final Map<Path, BufferedWriter> writers = new HashMap<>();
    private final Set<Path> failed = new HashSet<>();
    private final Timer timer = new Timer("LocalHistory", true);
    private boolean flushScheduled;

    /**
     *
     * @param dir The directory to store the files in
     */
    public LocalHistory(Path dir) {
        this.dir = dir;
    }

    //==========================
    // Add
    //==========================

    public synchronized void addMessage(String stream, String user, String text,
                                        boolean action, MsgTags tags) {
        append(stream, MESSAGES_FILE, new Entry(Type.MESSAGE, System.currentTimeMillis(),
                user, text, null, action, null, tagsToString(tags)).toJSON());
    }

    public synchronized void addPoints(String stream, String user, String text,
                                       String message, MsgTags tags, String id) {
        append(stream, POINTS_FILE, new Entry(Type.POINTS, System.currentTimeMillis(),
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
        append(stream, POINTS_FILE, o.toJSONString());
    }

    private Path getFile(String stream, String suffix) {
        if (stream == null || !VALID_STREAM.matcher(stream).matches()) {
            return null;
        }
        return dir.resolve(stream+suffix);
    }

    private void append(String stream, String suffix, String line) {
        Path file = getFile(stream, suffix);
        if (file == null || failed.contains(file)) {
            return;
        }
        try {
            BufferedWriter writer = writers.get(file);
            if (writer == null) {
                Files.createDirectories(dir);
                writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8,
                        StandardOpenOption.CREATE, StandardOpenOption.APPEND);
                writers.put(file, writer);
            }
            writer.write(line);
            writer.write('\n');
            scheduleFlush();
        }
        catch (IOException ex) {
            // Don't try again for this file during this session
            LOGGER.warning("[LocalHistory] Error writing "+file+": "+ex);
            failed.add(file);
            close(file);
        }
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
        Path messagesFile = getFile(stream, MESSAGES_FILE);
        Path pointsFile = getFile(stream, POINTS_FILE);
        if (messagesFile == null || limit <= 0) {
            return result;
        }
        // In case something is still in the buffer
        flush(messagesFile);
        flush(pointsFile);

        JSONParser parser = new JSONParser();
        List<Entry> messages = new ArrayList<>();
        readLinesBackwards(messagesFile, line -> {
            Entry entry = parse(parser, line);
            if (entry != null && entry.type == Type.MESSAGE) {
                messages.add(entry);
            }
            return messages.size() < limit;
        });

        // Status updates are newer than the redemption, so they come first
        Map<String, String> statuses = new HashMap<>();
        List<Entry> points = new ArrayList<>();
        readLinesBackwards(pointsFile, line -> {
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
     * Read the lines of a file starting with the last one.
     *
     * @param file The file (nothing is read if it doesn't exist)
     * @param consumer Receives the non-empty lines, returns false to stop
     * reading
     */
    private static void readLinesBackwards(Path file, Predicate<String> consumer) {
        if (file == null || !Files.isRegularFile(file)) {
            return;
        }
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
                            return;
                        }
                        end = i;
                    }
                }
                rest = Arrays.copyOfRange(data, 0, end);
            }
            acceptLine(rest, 0, rest.length, consumer);
        }
        catch (IOException ex) {
            LOGGER.warning("[LocalHistory] Error reading "+file+": "+ex);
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
        for (Path file : new ArrayList<>(writers.keySet())) {
            flush(file);
        }
    }

    private void flush(Path file) {
        BufferedWriter writer = writers.get(file);
        if (writer != null) {
            try {
                writer.flush();
            }
            catch (IOException ex) {
                LOGGER.warning("[LocalHistory] Error writing "+file+": "+ex);
                failed.add(file);
                close(file);
            }
        }
    }

    private void close(Path file) {
        BufferedWriter writer = writers.remove(file);
        if (writer != null) {
            try {
                writer.close();
            }
            catch (IOException ex) {
                LOGGER.warning("[LocalHistory] Error closing "+file+": "+ex);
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
        close(getFile(stream, MESSAGES_FILE));
        close(getFile(stream, POINTS_FILE));
    }

    /**
     * Write everything to the files and close them (until something is added
     * again).
     */
    public synchronized void closeAll() {
        Iterator<Path> it = new ArrayList<>(writers.keySet()).iterator();
        while (it.hasNext()) {
            close(it.next());
        }
    }

}
