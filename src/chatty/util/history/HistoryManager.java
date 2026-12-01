
package chatty.util.history;

import chatty.Helper;
import chatty.User;
import chatty.gui.components.settings.ChannelFormatter;
import chatty.util.irc.MsgTags;
import chatty.util.settings.Settings;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * History Manager which should be the entry point for getting historic chat
 * messages. The messages (and Channel Points redemptions) are recorded locally
 * while in a channel, so they can be shown when joining the channel again
 * later, for example after restarting Chatty.
 *
 * Originally this used the external recent-messages.robotty.de service, but
 * that turned out not to be reliable enough.
 *
 * @author m00hlti
 */
public class HistoryManager {

    private final Settings settings;
    private static final ChannelFormatter channelFormater = new ChannelFormatter();

    private final Object LOCK = new Object();

    private final Map<String, Long> latestMessageSeen = new HashMap<>();

    private final LocalHistory local;

    /**
     *
     * @param settings
     * @param dir The directory the local history is stored in
     */
    public HistoryManager(Settings settings, Path dir) {
        this.settings = settings;
        this.local = new LocalHistory(dir);
    }

    public void setMessageSeen(String stream) {
        synchronized (LOCK) {
            latestMessageSeen.put(stream, System.currentTimeMillis());
        }
    }

    /**
     * Whether something of this channel has already been shown during this
     * session (since opening the channel), in which case everything in the
     * local history has already been shown as well.
     *
     * @param stream
     * @return
     */
    public boolean hasMessageSeen(String stream) {
        synchronized (LOCK) {
            return latestMessageSeen.containsKey(stream);
        }
    }

    public void channelClosed(String stream) {
        synchronized (LOCK) {
            latestMessageSeen.remove(stream);
        }
        local.close(stream);
    }

    /**
     * Checks if a channel is on the exclusion list.
     *
     * @param channel Channel which should be checked
     * @return false if not excluded, true if
     */
    public boolean isChannelExcluded(String channel) {
        return settings.listContains("historyServiceExcluded", channelFormater.format(channel));
    }

    /**
     * Check whether the chat history feature is enabled.
     *
     * @return true if enabled, false otherwise
     */
    public boolean isEnabled() {
        return settings.getBoolean("historyServiceEnabled");
    }

    //==========================
    // Local history
    //==========================

    private boolean shouldRecord(User user, MsgTags tags) {
        if (user == null || !isEnabled()) {
            return false;
        }
        if (tags != null && tags.isHistoricMsg()) {
            return false;
        }
        if (!Helper.isRegularChannelStrict(user.getChannel())) {
            return false;
        }
        return !isChannelExcluded(user.getStream());
    }

    /**
     * Record a chat message that has been output.
     *
     * @param user
     * @param text
     * @param action
     * @param tags
     */
    public void recordMessage(User user, String text, boolean action, MsgTags tags) {
        if (shouldRecord(user, tags)) {
            local.addMessage(user.getStream(), user.getName(), text, action, tags);
        }
    }

    /**
     * Record a Channel Points redemption that has been output.
     *
     * @param user The user who redeemed
     * @param text The info text
     * @param message The attached message (may be null)
     * @param tags
     * @param id The redemption id (may be null)
     */
    public void recordPoints(User user, String text, String message, MsgTags tags, Object id) {
        if (shouldRecord(user, tags)) {
            local.addPoints(user.getStream(), user.getName(), text, message, tags,
                    id != null ? id.toString() : null);
        }
    }

    /**
     * Record the changed status of a Channel Points redemption.
     *
     * @param stream
     * @param id The redemption id
     * @param status The status
     */
    public void recordPointsStatus(String stream, Object id, String status) {
        if (isEnabled() && stream != null && id != null) {
            local.setPointsStatus(stream, id.toString(), status);
        }
    }

    /**
     * Get the locally stored history of a channel, in chronological order.
     *
     * @param stream
     * @return The entries (never null)
     */
    public List<LocalHistory.Entry> getHistory(String stream) {
        long limit = settings.getLong("historyServiceLimit");
        if (limit <= 0) {
            limit = 30;
        }
        return local.get(stream, (int) limit);
    }

    /**
     * Write everything of the local history to the files (e.g. when closing
     * Chatty).
     */
    public void save() {
        local.closeAll();
    }

}
