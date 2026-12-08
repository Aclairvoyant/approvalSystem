package com.approval.system.service.impl;

import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.GobangAiReviewResponse;
import com.approval.system.entity.GobangAiReview;
import com.approval.system.entity.GobangGame;
import com.approval.system.entity.GobangMove;
import com.approval.system.mapper.GobangAiReviewMapper;
import com.approval.system.mapper.GobangGameMapper;
import com.approval.system.mapper.GobangMoveMapper;
import com.approval.system.service.ISystemSettingService;
import com.approval.system.service.ai.AiCallException;
import com.approval.system.service.ai.AiEndpoint;
import com.approval.system.service.ai.AiModelClient;
import com.approval.system.service.ai.ChatApiFormat;
import com.approval.system.service.ai.ChatPrompt;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 五子棋复盘改用后台配置的文本模型：成功时标记为 ai，失败或未配置时退回本地启发式复盘。
 */
@ExtendWith(MockitoExtension.class)
class GobangReviewModelTest {

    private static final long GAME_ID = 7L;
    private static final long PLAYER_ID = 10L;

    @Mock
    private GobangGameMapper gobangGameMapper;

    @Mock
    private GobangMoveMapper gobangMoveMapper;

    @Mock
    private GobangAiReviewMapper gobangAiReviewMapper;

    @Mock
    private ISystemSettingService systemSettingService;

    @Mock
    private AiModelClient aiModelClient;

    private final ObjectMapper objectMapper = new ObjectMapper().findAndRegisterModules();

    private GobangReviewServiceImpl service;

    @BeforeEach
    void setUp() {
        service = new GobangReviewServiceImpl();
        service.setGobangGameMapper(gobangGameMapper);
        service.setGobangMoveMapper(gobangMoveMapper);
        service.setGobangAiReviewMapper(gobangAiReviewMapper);
        service.setGobangEngine(new GobangEngineImpl());
        service.setSystemSettingService(systemSettingService);
        service.setAiModelClient(aiModelClient);
        service.setObjectMapper(objectMapper);

        when(gobangGameMapper.selectById(GAME_ID)).thenReturn(GobangGame.builder().id(GAME_ID).blackPlayerId(PLAYER_ID).build());
        lenient().when(gobangMoveMapper.selectList(any())).thenReturn(List.of(GobangMove.builder()
                .gameId(GAME_ID).moveNumber(1).moveType("PLACE_STONE").rowIndex(7).colIndex(7).color(1).build()));
    }

    @Test
    void usesTheConfiguredChatModelAndMarksTheReviewAsAi() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(true, "openai_responses"));
        when(aiModelClient.chat(eq(ChatApiFormat.OPENAI_RESPONSES), any(AiEndpoint.class), any(ChatPrompt.class), eq("五子棋复盘")))
                .thenReturn("{\"overview\":\"开局稳健\",\"insights\":[{\"moveNumber\":1,\"playerColor\":1,\"rowIndex\":7,"
                        + "\"colIndex\":7,\"winRate\":55,\"bestMoveWinRate\":55,\"severity\":\"GOOD\",\"summary\":\"天元开局\"}]}");

        GobangAiReviewResponse review = service.reviewGame(GAME_ID, PLAYER_ID);

        assertThat(review.getSource()).isEqualTo("ai");
        assertThat(review.getOverview()).isEqualTo("开局稳健");
        ArgumentCaptor<AiEndpoint> endpoint = ArgumentCaptor.forClass(AiEndpoint.class);
        verify(aiModelClient).chat(eq(ChatApiFormat.OPENAI_RESPONSES), endpoint.capture(), any(ChatPrompt.class), eq("五子棋复盘"));
        assertThat(endpoint.getValue().model()).isEqualTo("gpt-test");
    }

    @Test
    void modelFailureFallsBackToTheLocalReview() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(true, "openai_chat"));
        when(aiModelClient.chat(any(), any(), any(), anyString()))
                .thenThrow(new AiCallException("五子棋复盘", 503, "overloaded"));

        GobangAiReviewResponse review = service.reviewGame(GAME_ID, PLAYER_ID);

        assertThat(review.getSource()).isEqualTo("heuristic");
        assertThat(review.getInsights()).isNotEmpty();
    }

    @Test
    void disabledModelSkipsTheCall() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(false, "openai_chat"));

        GobangAiReviewResponse review = service.reviewGame(GAME_ID, PLAYER_ID);

        assertThat(review.getSource()).isEqualTo("heuristic");
        verifyNoInteractions(aiModelClient);
    }

    @Test
    void reviewSavedByTheOldMiMoIntegrationIsStillServedAsAnAiReview() throws Exception {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(true, "openai_chat"));
        GobangAiReviewResponse saved = GobangAiReviewResponse.builder()
                .gameId(GAME_ID).source("mimo").overview("旧的 MiMo 复盘").build();
        when(gobangAiReviewMapper.selectOne(any())).thenReturn(GobangAiReview.builder()
                .gameId(GAME_ID).source("mimo").reviewData(objectMapper.writeValueAsString(saved)).build());

        GobangAiReviewResponse review = service.reviewGame(GAME_ID, PLAYER_ID);

        assertThat(review.getSource()).isEqualTo("mimo");
        assertThat(review.getOverview()).isEqualTo("旧的 MiMo 复盘");
        verifyNoInteractions(aiModelClient);
    }

    private static EffectiveVoiceModelSettings settings(boolean enabled, String chatFormat) {
        return EffectiveVoiceModelSettings.builder()
                .enabled(enabled)
                .chatBaseUrl("https://api.openai.com/v1")
                .chatAuthScheme("bearer")
                .chatApiKeyHeader("Authorization")
                .chatApiKey("sk-test")
                .chatModel("gpt-test")
                .chatFormat(chatFormat)
                .build();
    }
}
