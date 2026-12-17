package com.campus.seat.entity;

import java.time.LocalDateTime;

public class RuleConfig {
    private String configKey;
    private String configValue;
    private String configLabel;
    private String description;
    private LocalDateTime updatedAt;

    public String getConfigKey() { return configKey; }
    public void setConfigKey(String configKey) { this.configKey = configKey; }
    public String getConfigValue() { return configValue; }
    public void setConfigValue(String configValue) { this.configValue = configValue; }
    public String getConfigLabel() { return configLabel; }
    public void setConfigLabel(String configLabel) { this.configLabel = configLabel; }
    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description; }
    public LocalDateTime getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(LocalDateTime updatedAt) { this.updatedAt = updatedAt; }
}
