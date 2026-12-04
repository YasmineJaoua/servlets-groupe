package com.monitor.core;

public interface Notifier {
    String CONTEXT_KEY = "notifier";

    public void publish(String level, String source, String message);
}