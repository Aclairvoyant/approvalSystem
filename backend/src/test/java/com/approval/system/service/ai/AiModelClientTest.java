package com.approval.system.service.ai;

import com.approval.system.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.headerDoesNotExist;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * 两种接入格式的请求组装、鉴权头、响应解析和错误处理（MockRestServiceServer，不发真实请求）。
 */
class AiModelClientTest {

    private MockRestServiceServer server;
    private AiModelClient client;

    @BeforeEach
    void setUp() {
        RestTemplate restTemplate = new RestTemplate();
        server = MockRestServiceServer.bindTo(restTemplate).build();
        client = new AiModelClient(restTemplate, new ObjectMapper(),
                List.of(new ChatCompletionsProtocol(), new ResponsesProtocol()));
    }

    @Test
    void chatCompletionsSendsMessagesWithCustomKeyHeader() {
        server.expect(requestTo("https://mimo.example/v1/chat/completions"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("api-key", "mimo-key"))
                .andExpect(headerDoesNotExist("Authorization"))
                .andExpect(jsonPath("$.model").value("mimo-v2.5"))
                .andExpect(jsonPath("$.messages[0].role").value("system"))
                .andExpect(jsonPath("$.messages[0].content").value("抽取申请"))
                .andExpect(jsonPath("$.messages[1].role").value("user"))
                .andExpect(jsonPath("$.messages[1].content").value("明天想请假"))
                .andExpect(jsonPath("$.temperature").value(0.2))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"请假一天\"}}]}", MediaType.APPLICATION_JSON));

        String text = client.chat(ChatApiFormat.OPENAI_CHAT,
                new AiEndpoint("https://mimo.example/v1/", "api_key", "api-key", "mimo-key", "mimo-v2.5"),
                new ChatPrompt("抽取申请", "明天想请假", 0.2), "字段抽取");

        assertThat(text).isEqualTo("请假一天");
        server.verify();
    }

    @Test
    void chatCompletionsAcceptsFullUrlBearerAuthAndContentParts() {
        server.expect(requestTo("https://api.deepseek.com/v1/chat/completions"))
                .andExpect(header("Authorization", "Bearer ds-key"))
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andRespond(withSuccess(
                        "{\"choices\":[{\"message\":{\"content\":[{\"type\":\"text\",\"text\":\"O\"},{\"type\":\"text\",\"text\":\"K\"}]}}]}",
                        MediaType.APPLICATION_JSON));

        String text = client.chat(ChatApiFormat.OPENAI_CHAT,
                new AiEndpoint("https://api.deepseek.com/v1/chat/completions", "bearer", "Authorization", "ds-key", "deepseek-chat"),
                new ChatPrompt(null, "ping", null), "连接测试");

        assertThat(text).isEqualTo("OK");
        server.verify();
    }

    @Test
    void responsesSendsInstructionsAndInputWithoutTemperatureOrStorage() {
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("Authorization", "Bearer sk-test"))
                .andExpect(jsonPath("$.model").value("gpt-test"))
                .andExpect(jsonPath("$.instructions").value("抽取申请"))
                .andExpect(jsonPath("$.input").value("明天想请假"))
                .andExpect(jsonPath("$.store").value(false))
                .andExpect(jsonPath("$.temperature").doesNotExist())
                .andExpect(jsonPath("$.messages").doesNotExist())
                .andRespond(withSuccess("""
                        {"status":"completed","output":[
                          {"type":"reasoning","summary":[]},
                          {"type":"message","role":"assistant","content":[{"type":"output_text","text":"请假一天","annotations":[]}]}
                        ]}""", MediaType.APPLICATION_JSON));

        String text = client.chat(ChatApiFormat.OPENAI_RESPONSES,
                new AiEndpoint("https://api.openai.com/v1", "bearer", "Authorization", "sk-test", "gpt-test"),
                new ChatPrompt("抽取申请", "明天想请假", 0.2), "字段抽取");

        assertThat(text).isEqualTo("请假一天");
        server.verify();
    }

    @Test
    void responsesUsesTheFinalAnswerWhenCommentaryIsPresent() {
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess("""
                        {"output":[
                          {"type":"message","phase":"commentary","content":[{"type":"output_text","text":"先看一下棋谱"}]},
                          {"type":"message","phase":"final_answer","content":[{"type":"output_text","text":"{\\"overview\\":\\"好棋\\"}"}]}
                        ]}""", MediaType.APPLICATION_JSON));

        String text = client.chat(ChatApiFormat.OPENAI_RESPONSES, openAiEndpoint(), new ChatPrompt("复盘", "棋谱", null), "五子棋复盘");

        assertThat(text).isEqualTo("{\"overview\":\"好棋\"}");
    }

    @Test
    void responsesRefusalIsReportedAsFailure() {
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withSuccess("""
                        {"output":[{"type":"message","content":[{"type":"refusal","refusal":"无法协助"}]}]}""",
                        MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.chat(ChatApiFormat.OPENAI_RESPONSES, openAiEndpoint(),
                new ChatPrompt(null, "x", null), "字段抽取"))
                .isInstanceOf(AiCallException.class)
                .extracting("detail").asString().contains("拒绝").contains("无法协助");
    }

    @Test
    void providerErrorIsKeptForAdminsButHiddenFromUsers() {
        server.expect(requestTo("https://api.openai.com/v1/responses"))
                .andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                        .contentType(MediaType.APPLICATION_JSON)
                        .body("{\"error\":{\"message\":\"Incorrect API key provided\",\"type\":\"invalid_request_error\"}}"));

        assertThatThrownBy(() -> client.chat(ChatApiFormat.OPENAI_RESPONSES, openAiEndpoint(),
                new ChatPrompt(null, "x", null), "字段抽取"))
                .isInstanceOfSatisfying(AiCallException.class, e -> {
                    assertThat(e.getCode()).isEqualTo(BusinessException.SERVICE_UNAVAILABLE);
                    assertThat(e.getHttpStatus()).isEqualTo(401);
                    assertThat(e.getDetail()).isEqualTo("Incorrect API key provided");
                    assertThat(e.getMessage()).isEqualTo("字段抽取服务调用失败，请稍后重试");
                    assertThat(e.describe()).isEqualTo("HTTP 401：Incorrect API key provided");
                });
    }

    @Test
    void transcribeSendsMiMoAudioPayloadToChatCompletions() {
        server.expect(requestTo("https://mimo.example/v1/chat/completions"))
                .andExpect(header("api-key", "asr-key"))
                .andExpect(jsonPath("$.model").value("mimo-v2.5-asr"))
                .andExpect(jsonPath("$.messages[0].role").value("user"))
                .andExpect(jsonPath("$.messages[0].content[0].type").value("input_audio"))
                .andExpect(jsonPath("$.messages[0].content[0].input_audio.data").value(startsWith("data:audio/wav;base64,")))
                .andExpect(jsonPath("$.asr_options.language").value("zh"))
                .andRespond(withSuccess("{\"choices\":[{\"message\":{\"content\":\"明天想请假\"}}]}", MediaType.APPLICATION_JSON));

        String text = client.transcribe(
                new AiEndpoint("https://mimo.example/v1", "api_key", "api-key", "asr-key", "mimo-v2.5-asr"),
                new byte[]{1, 2, 3}, "audio/wav", null, "语音识别");

        assertThat(text).isEqualTo("明天想请假");
        server.verify();
    }

    @Test
    void missingBaseUrlFailsWithoutSendingARequest() {
        assertThatThrownBy(() -> client.chat(ChatApiFormat.OPENAI_CHAT,
                new AiEndpoint(" ", "bearer", null, "key", "m"), new ChatPrompt(null, "x", null), "字段抽取"))
                .isInstanceOf(AiCallException.class)
                .extracting("detail").isEqualTo("服务地址未配置");
        server.verify();
    }

    @Test
    void endpointToStringDoesNotLeakTheKey() {
        assertThat(new AiEndpoint("https://x", "bearer", null, "sk-secret-value", "m").toString())
                .doesNotContain("sk-secret-value");
    }

    @Test
    void formatCodesAreParsedStrictlyForInputAndLenientlyForStoredValues() {
        assertThat(ChatApiFormat.fromCode(null)).isEqualTo(ChatApiFormat.OPENAI_CHAT);
        assertThat(ChatApiFormat.fromCode(" OPENAI-RESPONSES ")).isEqualTo(ChatApiFormat.OPENAI_RESPONSES);
        assertThatThrownBy(() -> ChatApiFormat.fromCode("anthropic"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("不支持的接入格式: anthropic")
                .extracting("code").isEqualTo(BusinessException.BAD_REQUEST);
        assertThat(ChatApiFormat.fromCodeOrDefault("anthropic")).isEqualTo(ChatApiFormat.OPENAI_CHAT);
    }

    private static AiEndpoint openAiEndpoint() {
        return new AiEndpoint("https://api.openai.com/v1", "bearer", "Authorization", "sk-test", "gpt-test");
    }
}
