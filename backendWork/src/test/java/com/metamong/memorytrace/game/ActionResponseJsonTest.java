package com.metamong.memorytrace.game;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.metamong.memorytrace.game.dto.ActionResponse;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;

/** 행동 응답의 선택 필드 생략 (docs/backend_design.md 4.0, 4.8). DB 없이 실행한다. */
class ActionResponseJsonTest {

    private final ObjectMapper objectMapper = Jackson2ObjectMapperBuilder.json().build();

    @Test
    void successKeepsEmptyInferredList() throws JsonProcessingException {
        JsonNode json = json(ActionResponse.investigated("기록", 20L, List.of(), null));

        assertThat(fieldNames(json)).containsExactlyInAnyOrder(
                "result", "scoreDelta", "message", "newClueIds", "inferredClueIds", "state");
        assertThat(json.get("result").asText()).isEqualTo("SUCCESS");
        assertThat(json.get("newClueIds")).extracting(JsonNode::asLong).containsExactly(20L);
        assertThat(json.get("inferredClueIds")).isEmpty();
    }

    @Test
    void rejectedOmitsEveryOptionalField() throws JsonProcessingException {
        JsonNode json = json(ActionResponse.rejected("거절", null));

        assertThat(fieldNames(json)).containsExactlyInAnyOrder("result", "scoreDelta", "message", "state");
        assertThat(json.get("scoreDelta").asInt()).isZero();
    }

    private JsonNode json(ActionResponse response) throws JsonProcessingException {
        return objectMapper.readTree(objectMapper.writeValueAsString(response));
    }

    private static List<String> fieldNames(JsonNode node) {
        List<String> names = new ArrayList<>();
        node.fieldNames().forEachRemaining(names::add);
        return names;
    }
}
