
package com.monitor.notif;

import java.util.UUID;

public class Notification {

    private final String id;
    private final String level;
    private final String message;
    private final String source;
    private final long timestamp;

    public Notification(String level, String source,
                        String message, long timestamp) {
        this.id = UUID.randomUUID().toString();
        this.level = level;
        this.source = source;
        this.message = message;
        this.timestamp = timestamp;
    }

    public Notification(String id, String level, String source,
                        String message, long timestamp) {
        this.id = id;
        this.level = level;
        this.source = source;
        this.message = message;
        this.timestamp = timestamp;
    }

    public String getId() {
        return id;
    }

    public String getLevel() {
        return level;
    }

    public String getMessage() {
        return message;
    }

    public String getSource() {
        return source;
    }

    public long getTimestamp() {
        return timestamp;
    }
}
