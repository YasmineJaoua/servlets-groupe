package com.monitor.db;

/** Evenement de la frise : type = "task" ou "notif". */
public record TimelineEvent(long ts, String type, String level, String label) {}
