package com.tianji.aigc.service.impl;

import com.alibaba.fastjson.JSONObject;
import com.tianji.aigc.service.AudioService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyEmitter;

import java.util.Base64;
import java.util.Map;

@Slf4j
@Service
public class OpenAIAudioServiceImpl implements AudioService {


    @Resource
    private WebClient webClient;


    @Value("sk-ws-H.RXEPIXL.RuVk.MEUCIGIZfHNng4KJnxRl_Pti6i6oeZFT6U-Jp9vLIUSTjUtrAiEAnkLB7LDPx9cog7yP_HkW5XblIOXRn_aFLR1XZ2tD8hk")
    private String apiKey;




    @Override
    public ResponseBodyEmitter ttsStream(String text) {


        ResponseBodyEmitter emitter =
                new ResponseBodyEmitter();


        String url =
                "https://dashscope.aliyuncs.com/api/v1/services/audio/tts/SpeechSynthesizer";


        Map<String,Object> body =
                Map.of(
                        "model",
                        "qwen-audio-3.0-tts-flash",

                        "input",
                        Map.of(
                                "text",
                                text,

                                "voice",
                                "longanhuan_v3.6",

                                "format",
                                "wav",

                                "sample_rate",
                                24000
                        )
                );


        webClient.post()
                .uri(url)
                .header(
                        "Authorization",
                        "Bearer " + apiKey
                )
                .header(
                        "X-DashScope-SSE",
                        "enable"
                )
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToFlux(String.class)
                .subscribe(
                        data -> {

                            try {

                                JSONObject json =
                                        JSONObject.parseObject(data);


                                JSONObject output =
                                        json.getJSONObject("output");

                                if (output == null) {
                                    return;
                                }


                                JSONObject audio =
                                        output.getJSONObject("audio");

                                if (audio == null) {
                                    return;
                                }


                                String audioBase64 =
                                        audio.getString("data");


                                // 有些结束事件data为空
                                if (audioBase64 == null ||
                                        audioBase64.isEmpty()) {
                                    return;
                                }


                                // Base64 -> 音频byte
                                byte[] audioBytes =
                                        Base64.getDecoder()
                                                .decode(audioBase64);


                                // 推送给前端
                                emitter.send(audioBytes);


                            } catch (Exception e) {

                                emitter.completeWithError(e);

                            }

                        },
                        emitter::completeWithError,
                        emitter::complete
                );


        return emitter;
    }

    @Override
    public String stt(MultipartFile audioFile) {

        try {
            // 1. 音频文件转纯 Base64（注意：不要加 data:... 前缀）
            byte[] bytes = audioFile.getBytes();
            String audioBase64 = Base64.getEncoder().encodeToString(bytes);


            // 2. 构造请求参数
            Map<String, Object> requestBody = Map.of(
                    "model", "qwen3-asr-flash",
                    "input", Map.of(
                            "audio", audioBase64
                    )
            );


            // 3. 调用百炼 ASR 转录接口
            String result = webClient.post()
                    .uri("https://dashscope.aliyuncs.com/api/v1/services/audio/asr/transcription")
                    .header(
                            "Authorization",
                            "Bearer " + apiKey
                    )
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(requestBody)
                    .retrieve()
                    .bodyToMono(String.class)
                    .block();


            log.info("语音识别结果: {}", result);
            return result;


        } catch (Exception e) {
            log.error("语音识别失败", e);
            throw new RuntimeException("语音识别失败", e);
        }
    }

}
