package com.example.gifserverv2.global.discord;

import lombok.extern.slf4j.Slf4j;
import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.events.session.ReadyEvent;
import net.dv8tion.jda.api.hooks.ListenerAdapter;

import java.util.stream.Collectors;

@Slf4j
public class DiscordReadyListener extends ListenerAdapter {

    @Override
    public void onReady(ReadyEvent event) {
        JDA jda = event.getJDA();
        String guilds = jda.getGuilds().stream()
                .map(guild -> guild.getName() + "(" + guild.getId() + ")")
                .collect(Collectors.joining(", "));
        log.info("Discord bot connected. bot={}, guilds=[{}]", jda.getSelfUser().getName(), guilds);
    }
}
