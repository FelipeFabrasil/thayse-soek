package com.sabrinadecker.scheduling.whatsapp;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "app.evolution")
public class EvolutionProperties {

    private String baseUrl = "";
    private String apiKey = "";
    private String instance = "";
    private boolean enabled;

    public String getBaseUrl() {
        return baseUrl;
    }

    public void setBaseUrl(String baseUrl) {
        this.baseUrl = baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getInstance() {
        return instance;
    }

    public void setInstance(String instance) {
        this.instance = instance;
    }

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public boolean isConfigured() {
        return enabled
                && baseUrl != null
                && !baseUrl.isBlank()
                && apiKey != null
                && !apiKey.isBlank()
                && instance != null
                && !instance.isBlank();
    }
}
