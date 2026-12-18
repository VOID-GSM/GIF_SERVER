package com.example.gifserverv2.global.discord;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.JDABuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Collections;

@Slf4j
@Configuration
public class DiscordBotConfig {

    @Value("${app.discord.bot-token:}")
    private String botToken;

    @Bean
    @ConditionalOnProperty(value = "app.discord.bot-token")
    public JDA jda() {
        if (botToken == null || botToken.isBlank()) {
            log.warn("Discord bot token is not set; bot not started.");
            return null;
        }

        try {
            JDA jda = JDABuilder.createLight(botToken, Collections.emptyList())
                    .addEventListeners(new DiscordReadyListener())
                    .build();
            log.info("Discord bot login requested");
            return jda;
        } catch (RuntimeException e) {
            log.error("Discord bot login failed. Running without Discord notifications.", e);
            return null;
        }
    }
}
