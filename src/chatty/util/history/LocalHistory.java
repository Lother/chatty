
package chatty.util.history;

import chatty.util.irc.MsgTags;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.Map;
import java.util.Timer;
import java.util.TimerTask;
import java.util.logging.Logger;
import org.json.simple.JSONArray;
import org.json.simple.JSONObject;
import org.json.simple.parser.JSONParser;

/**
 * Stores chat messages and Channel Points redemptions of channels locally, so
 * they can be shown again as history when joining the channel later (e.g.
 * after restarting Chatty).
 *
 * @author tduva
 */
public class LocalHistory {

    private static final Logger LOGGER = Logger.getLogger(LocalHistory.class.getName());

    private static final long MAX_AGE = 24*60*60*1000L;
    private static final int MAX_MESSAGES = 300;
    private static final int MAX_POINTS = 100;
    private static final long SAVE_DELAY = 60*1000L;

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
                      String message, boolean action, String id, String tags,
                      String status) {
            this.type = type;
            this.time = time;
            this.user = user;
            this.text = text;
            this.message = message;
            this.action = action;
            this.id = id;
            this.tags = tags;
            this.status = status;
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

        private JSONObject toJSON() {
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
            if (status != null) {
                o.put("s", status);
            }
            return o;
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
                    (String) o.get("id"), tags != null ? tags : "",
                    (String) o.get("s"));
        }

    }

    private final Path file;
    private final Map<String, LinkedList<Entry>> data = new HashMap<>();
    private final Timer timer = new Timer("LocalHistory", true);
    private final Object saveLock = new Object();
    private boolean dirty;
    private boolean saveScheduled;

    /**
     *
     * @param file The file to load from and save to
     */
    public LocalHistory(Path file) {
        this.file = file;
        load();
    }

    //==========================
    // Add
    //==========================

    public synchronized void addMessage(String stream, String user, String text,
                                        boolean action, MsgTags tags) {
        add(stream, new Entry(Type.MESSAGE, System.currentTimeMillis(),
                user, text, null, action, null, tagsToString(tags), null));
    }

    public synchronized void addPoints(String stream, String user, String text,
                                       String message, MsgTags tags, String id) {
        add(stream, new Entry(Type.POINTS, System.currentTimeMillis(),
                user, text, message, false, id, tagsToString(tags), null));
    }

    /**
     * Set the status of a stored redemption.
     *
     * @param stream
     * @param id The redemption id
     * @param status The status (e.g. "fulfilled")
     */
    public synchronized void setPointsStatus(String stream, String id, String status) {
        LinkedList<Entry> entries = data.get(stream);
        if (entries == null || id == null) {
            return;
        }
        for (Entry entry : entries) {
            if (entry.type == Type.POINTS && id.equals(entry.id)) {
                entry.status = status;
                changed();
            }
        }
    }

    private void add(String stream, Entry entry) {
        LinkedList<Entry> entries = data.computeIfAbsent(stream, k -> new LinkedList<>());
        entries.add(entry);
        prune(entries, entry.time);
        changed();
    }

    /**
     * Remove entries that are too old or exceed the maximum number per type.
     *
     * @param entries Entries in chronological order
     * @param now Current time
     */
    private static void prune(LinkedList<Entry> entries, long now) {
        int messages = 0;
        int points = 0;
        Iterator<Entry> it = entries.descendingIterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            boolean remove = now - entry.time > MAX_AGE;
            if (entry.type == Type.MESSAGE) {
                remove = remove || ++messages > MAX_MESSAGES;
            }
            else {
                remove = remove || ++points > MAX_POINTS;
            }
            if (remove) {
                it.remove();
            }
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
     * chat messages and the last redemptions (each up to the given limit) of
     * the last 24 hours. Since redemptions are less frequent they may be older
     * than the oldest included chat message.
     *
     * @param stream
     * @param limit The maximum number of chat messages and of redemptions
     * @return The entries (never null)
     */
    public synchronized List<Entry> get(String stream, int limit) {
        List<Entry> result = new ArrayList<>();
        LinkedList<Entry> entries = data.get(stream);
        if (entries == null) {
            return result;
        }
        long now = System.currentTimeMillis();
        int messages = 0;
        int points = 0;
        Iterator<Entry> it = entries.descendingIterator();
        while (it.hasNext()) {
            Entry entry = it.next();
            if (now - entry.time > MAX_AGE) {
                break;
            }
            if (entry.type == Type.MESSAGE ? ++messages <= limit : ++points <= limit) {
                result.add(0, entry);
            }
        }
        return result;
    }

    //==========================
    // Load/Save
    //==========================

    private synchronized void changed() {
        dirty = true;
        if (!saveScheduled) {
            saveScheduled = true;
            timer.schedule(new TimerTask() {

                @Override
                public void run() {
                    save();
                }
            }, SAVE_DELAY);
        }
    }

    private void load() {
        if (!Files.exists(file)) {
            return;
        }
        try {
            String content = new String(Files.readAllBytes(file), StandardCharsets.UTF_8);
            JSONObject root = (JSONObject) new JSONParser().parse(content);
            JSONObject channels = (JSONObject) root.get("channels");
            long now = System.currentTimeMillis();
            int count = 0;
            for (Object key : channels.keySet()) {
                LinkedList<Entry> entries = new LinkedList<>();
                for (Object item : (JSONArray) channels.get(key)) {
                    Entry entry = Entry.fromJSON((JSONObject) item);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
                entries.sort((a, b) -> Long.compare(a.time, b.time));
                prune(entries, now);
                if (!entries.isEmpty()) {
                    data.put((String) key, entries);
                    count += entries.size();
                }
            }
            LOGGER.info("[LocalHistory] Loaded "+count+" entries of "+data.size()+" channels");
        }
        catch (Exception ex) {
            LOGGER.warning("[LocalHistory] Error loading "+file+": "+ex);
        }
    }

    /**
     * Save to file, if anything changed since the last save.
     */
    public void save() {
        String content;
        synchronized (this) {
            saveScheduled = false;
            if (!dirty) {
                return;
            }
            dirty = false;
            long now = System.currentTimeMillis();
            JSONObject channels = new JSONObject();
            for (Map.Entry<String, LinkedList<Entry>> e : data.entrySet()) {
                prune(e.getValue(), now);
                if (!e.getValue().isEmpty()) {
                    JSONArray entries = new JSONArray();
                    for (Entry entry : e.getValue()) {
                        entries.add(entry.toJSON());
                    }
                    channels.put(e.getKey(), entries);
                }
            }
            JSONObject root = new JSONObject();
            root.put("version", 1);
            root.put("channels", channels);
            content = root.toJSONString();
        }
        synchronized (saveLock) {
            write(content);
        }
    }
    
    private void write(String content) {
        try {
            Path temp = file.resolveSibling(file.getFileName()+".tmp");
            Files.write(temp, content.getBytes(StandardCharsets.UTF_8));
            try {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            }
            catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
            }
        }
        catch (IOException ex) {
            LOGGER.warning("[LocalHistory] Error saving "+file+": "+ex);
            synchronized (this) {
                dirty = true;
            }
        }
    }

}
