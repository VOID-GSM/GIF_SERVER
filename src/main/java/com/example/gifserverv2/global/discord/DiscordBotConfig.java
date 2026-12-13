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
            log.warn("디스코드 봇 토큰이 설정되지 않아 봇 실행을 실패했습니다.");
            return null;
        }

        try {
            JDA jda = JDABuilder.createLight(botToken, Collections.emptyList())
                    .addEventListeners(new DiscordReadyListener())
                    .build();
            log.info("디스코드 봇 로그인 요청 완료");
            return jda;
        } catch (RuntimeException e) {
            log.error("디스코드 봇 로그인 실패. 디스코드 알림 없이 실행합니다.", e);
            return null;
        }
    }
}
