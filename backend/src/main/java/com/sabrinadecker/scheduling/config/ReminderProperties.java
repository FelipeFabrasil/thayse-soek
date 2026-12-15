package com.sabrinadecker.scheduling.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.reminders")
public class ReminderProperties {

    /** Hours before start when automatic reminders become due. */
    private int hoursBefore = 24;

    /** How often the scheduler scans for due reminders (ms). */
    private long checkIntervalMs = 300_000L;

    public int getHoursBefore() {
        return hoursBefore;
    }

    public void setHoursBefore(int hoursBefore) {
        this.hoursBefore = hoursBefore;
    }

    public long getCheckIntervalMs() {
        return checkIntervalMs;
    }

    public void setCheckIntervalMs(long checkIntervalMs) {
        this.checkIntervalMs = checkIntervalMs;
    }
}
