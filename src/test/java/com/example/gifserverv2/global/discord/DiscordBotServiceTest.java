package com.example.gifserverv2.global.discord;

import net.dv8tion.jda.api.JDA;
import net.dv8tion.jda.api.Permission;
import net.dv8tion.jda.api.entities.Guild;
import net.dv8tion.jda.api.entities.Member;
import net.dv8tion.jda.api.entities.Message;
import net.dv8tion.jda.api.entities.MessageEmbed;
import net.dv8tion.jda.api.entities.Role;
import net.dv8tion.jda.api.entities.channel.concrete.ThreadChannel;
import net.dv8tion.jda.api.entities.channel.middleman.GuildMessageChannel;
import net.dv8tion.jda.api.entities.channel.middleman.StandardGuildMessageChannel;
import net.dv8tion.jda.api.requests.restaction.MessageCreateAction;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.Collection;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_SELF;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class DiscordBotServiceTest {

    private static final String GSM_ROLE = "111";
    private static final String VOID_ROLE = "222";

    private DiscordBotService discordBotService;
    private MessageCreateAction action;
    private JDA jda;
    private StandardGuildMessageChannel channel;
    private Member selfMember;
    private Role gsmRole;

    @BeforeEach
    void setUp() {
        jda = mock(JDA.class);
        Guild guild = mock(Guild.class);
        channel = mock(StandardGuildMessageChannel.class);
        selfMember = mock(Member.class);
        action = mock(MessageCreateAction.class, RETURNS_SELF);
        when(jda.getStatus()).thenReturn(JDA.Status.CONNECTED);
        when(jda.getChannelById(StandardGuildMessageChannel.class, "1")).thenReturn(channel);
        when(channel.getGuild()).thenReturn(guild);
        when(guild.getSelfMember()).thenReturn(selfMember);
        when(selfMember.getPermissions(channel)).thenReturn(EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND));
        gsmRole = mock(Role.class);
        when(gsmRole.isMentionable()).thenReturn(true);
        when(guild.getRoleById(GSM_ROLE)).thenReturn(gsmRole);
        when(channel.sendMessage(anyString())).thenReturn(action);

        discordBotService = new DiscordBotService();
        ReflectionTestUtils.setField(discordBotService, "jda", jda);
        ReflectionTestUtils.setField(discordBotService, "noticeChannelIds", "1");
    }

    @Test
    void 멘션_제목_본문_순서의_일반_메시지로_보낸다() {
        discordBotService.sendNotice("중간 발표 안내", "오후 2시에 진행합니다.", null, List.of(GSM_ROLE));

        assertThat(sentMessage()).isEqualTo("<@&111>\n# 중간 발표 안내\n오후 2시에 진행합니다.");
    }

    @Test
    void 채널이_있는_서버의_역할만_멘션을_허용한다() {
        discordBotService.sendNotice("제목", "내용", null, List.of(GSM_ROLE, VOID_ROLE));

        assertThat(sentMessage()).startsWith("<@&111>\n#");
        verify(action).setAllowedMentions(EnumSet.noneOf(Message.MentionType.class));
        verify(action).mentionRoles(List.of(GSM_ROLE));
    }

    @Test
    void 멘션할_역할이_없으면_제목부터_보낸다() {
        discordBotService.sendNotice("제목", "내용", null, List.of(VOID_ROLE));

        assertThat(sentMessage()).isEqualTo("# 제목\n내용");
    }

    @Test
    void 제목_접두어가_있으면_제목_앞에_붙인다() {
        ReflectionTestUtils.setField(discordBotService, "titlePrefix", "[개발]");

        discordBotService.sendNotice("제목", "내용", null, List.of());

        assertThat(sentMessage()).isEqualTo("# [개발] 제목\n내용");
    }

    @Test
    void 메시지_길이_제한을_넘으면_자른다() {
        discordBotService.sendNotice("제목", "가".repeat(Message.MAX_CONTENT_LENGTH), null, List.of(GSM_ROLE));

        assertThat(sentMessage())
                .hasSize(Message.MAX_CONTENT_LENGTH)
                .startsWith("<@&111>\n# 제목\n")
                .endsWith("…");
    }

    @Test
    void 자르는_위치가_이모지_가운데면_이모지_앞에서_자른다() {
        String prefix = "# 제목\n";
        String content = "가".repeat(Message.MAX_CONTENT_LENGTH - 2 - prefix.length()) + "😀" + "가".repeat(10);

        discordBotService.sendNotice("제목", content, null, List.of());

        String sent = sentMessage();
        assertThat(sent).hasSize(Message.MAX_CONTENT_LENGTH - 1).endsWith("가…");
        assertThat(Character.isHighSurrogate(sent.charAt(sent.length() - 2))).isFalse();
    }

    @Test
    void 링크가_있으면_본문_아래에_바로가기를_붙인다() {
        discordBotService.sendNotice("제목", "내용", "https://gif.io.kr/notice/1", List.of());

        assertThat(sentMessage()).isEqualTo("# 제목\n내용\n\n[공지 보러 가기](<https://gif.io.kr/notice/1>)");
    }

    @Test
    void 바로가기_문구를_지정하면_그_문구로_링크를_붙인다() {
        discordBotService.sendNotice("제목", "내용", "https://gif.io.kr/rank", "순위 확인하러 가기", List.of());

        assertThat(sentMessage()).isEqualTo("# 제목\n내용\n\n[순위 확인하러 가기](<https://gif.io.kr/rank>)");
    }

    @Test
    void 메시지_길이_제한을_넘어도_링크는_남기고_본문을_자른다() {
        String link = "\n\n[공지 보러 가기](<https://gif.io.kr/notice/1>)";

        discordBotService.sendNotice("제목", "가".repeat(Message.MAX_CONTENT_LENGTH), "https://gif.io.kr/notice/1", List.of());

        assertThat(sentMessage())
                .hasSize(Message.MAX_CONTENT_LENGTH)
                .startsWith("# 제목\n")
                .endsWith("…" + link);
    }

    @Test
    void 메시지_보내기_권한이_없으면_보내지_않는다() {
        when(selfMember.getPermissions(channel)).thenReturn(EnumSet.of(Permission.VIEW_CHANNEL));

        discordBotService.sendNotice("제목", "내용", null, List.of());

        verify(channel, never()).sendMessage(anyString());
    }

    @Test
    void 채널을_찾지_못하면_다음_채널로_보낸다() {
        ReflectionTestUtils.setField(discordBotService, "noticeChannelIds", "999,1");

        discordBotService.sendNotice("제목", "내용", null, List.of());

        assertThat(sentMessage()).isEqualTo("# 제목\n내용");
    }

    @Test
    void 전송_결과를_성공_실패_콜백으로_받는다() {
        discordBotService.sendNotice("제목", "내용", null, List.of());

        verify(action).queue(any(), any());
        verify(action, never()).queue();
    }

    @Test
    void 스레드_채널_ID면_보내지_않는다() {
        ThreadChannel thread = mock(ThreadChannel.class);
        when(jda.getChannelById(GuildMessageChannel.class, "2")).thenReturn(thread);
        Guild guild = channel.getGuild();
        when(thread.getGuild()).thenReturn(guild);
        when(selfMember.getPermissions(thread)).thenReturn(EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND));
        when(thread.sendMessage(anyString())).thenReturn(action);
        ReflectionTestUtils.setField(discordBotService, "noticeChannelIds", "2");

        discordBotService.sendNotice("제목", "내용", null, List.of());

        verify(thread, never()).sendMessage(anyString());
        verify(channel, never()).sendMessage(anyString());
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void 멘션_허용이_아닌_역할이면_경고를_남기고_그대로_보낸다(CapturedOutput output) {
        when(gsmRole.isMentionable()).thenReturn(false);

        discordBotService.sendNotice("제목", "내용", null, List.of(GSM_ROLE));

        assertThat(sentMessage()).isEqualTo("<@&111>\n# 제목\n내용");
        verify(action).mentionRoles(List.of(GSM_ROLE));
        assertThat(output).contains("Roles are not mentionable, so members will not be notified", "roleIds=[" + GSM_ROLE + "]");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void 봇에게_전체_멘션_권한이_있으면_멘션_경고를_남기지_않는다(CapturedOutput output) {
        when(gsmRole.isMentionable()).thenReturn(false);
        when(selfMember.getPermissions(channel)).thenReturn(EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_MENTION_EVERYONE));

        discordBotService.sendNotice("제목", "내용", null, List.of(GSM_ROLE));

        assertThat(sentMessage()).isEqualTo("<@&111>\n# 제목\n내용");
        assertThat(output).doesNotContain("Roles are not mentionable");
    }

    @Test
    void 이미지가_있으면_텍스트는_그대로_두고_이미지마다_임베드를_순서대로_붙인다() {
        grantEmbedLinks();
        List<String> urls = List.of("https://api.gif.io.kr/files/notice/c.png", "https://api.gif.io.kr/files/notice/a.jpg");

        discordBotService.sendNotice("제목", "내용", "https://gif.io.kr/notice/1", "공지 보러 가기", List.of(GSM_ROLE), urls);

        assertThat(sentMessage()).isEqualTo("<@&111>\n# 제목\n내용\n\n[공지 보러 가기](<https://gif.io.kr/notice/1>)");
        assertThat(sentEmbedImageUrls()).containsExactlyElementsOf(urls);
        verify(action).mentionRoles(List.of(GSM_ROLE));
        verify(action).queue(any(), any());
    }

    @Test
    void 이미지가_최대_임베드_수를_넘으면_앞에서부터_최대_수만_붙인다() {
        grantEmbedLinks();
        List<String> urls = IntStream.rangeClosed(1, Message.MAX_EMBED_COUNT + 2)
                .mapToObj(i -> "https://api.gif.io.kr/files/notice/" + i + ".png")
                .toList();

        discordBotService.sendNotice("제목", "내용", null, "공지 보러 가기", List.of(), urls);

        assertThat(sentEmbedImageUrls()).containsExactlyElementsOf(urls.subList(0, Message.MAX_EMBED_COUNT));
    }

    @Test
    void 이미지가_없거나_null이면_임베드를_붙이지_않는다() {
        discordBotService.sendNotice("제목", "내용", null, "공지 보러 가기", List.of(), List.of());
        discordBotService.sendNotice("제목", "내용", null, "공지 보러 가기", List.of(), null);

        assertNoEmbedsSet();
    }

    @Test
    void 기존_오버로드는_임베드를_붙이지_않는다() {
        discordBotService.sendNotice("제목", "내용", null, List.of());
        discordBotService.sendNotice("제목", "내용", null, "순위 확인하러 가기", List.of());

        assertNoEmbedsSet();
    }

    @Test
    void 임베드로_만들_수_없는_이미지_URL은_빼고_나머지로_보낸다() {
        grantEmbedLinks();
        discordBotService.sendNotice("제목", "내용", null, "공지 보러 가기", List.of(),
                Arrays.asList("ftp://bad/a.png", null, " ", "https://api.gif.io.kr/files/notice/ok.png"));

        assertThat(sentMessage()).isEqualTo("# 제목\n내용");
        assertThat(sentEmbedImageUrls()).containsExactly("https://api.gif.io.kr/files/notice/ok.png");
    }

    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void 링크_임베드_권한이_없으면_경고를_남기고_이미지_없이_글만_보낸다(CapturedOutput output) {
        discordBotService.sendNotice("제목", "내용", null, "공지 보러 가기", List.of(),
                List.of("https://api.gif.io.kr/files/notice/a.png"));

        assertThat(sentMessage()).isEqualTo("# 제목\n내용");
        assertThat(mockingDetails(action).getInvocations())
                .noneMatch(invocation -> invocation.getMethod().getName().equals("setEmbeds"));
        verify(action).queue(any(), any());
        assertThat(output).contains("Bot lacks MESSAGE_EMBED_LINKS; sending notice without images", "imageCount=1");
    }

    private void grantEmbedLinks() {
        when(selfMember.getPermissions(channel))
                .thenReturn(EnumSet.of(Permission.VIEW_CHANNEL, Permission.MESSAGE_SEND, Permission.MESSAGE_EMBED_LINKS));
    }

    private void assertNoEmbedsSet() {
        assertThat(mockingDetails(action).getInvocations())
                .noneMatch(invocation -> invocation.getMethod().getName().equals("setEmbeds"));
        verify(action, times(2)).queue(any(), any());
    }

    @SuppressWarnings("unchecked")
    private List<String> sentEmbedImageUrls() {
        ArgumentCaptor<Collection<MessageEmbed>> captor = ArgumentCaptor.forClass(Collection.class);
        verify(action).setEmbeds(captor.capture());
        return captor.getValue().stream()
                .map(embed -> embed.getImage().getUrl())
                .toList();
    }

    private String sentMessage() {
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(channel).sendMessage(captor.capture());
        return captor.getValue();
    }
}
