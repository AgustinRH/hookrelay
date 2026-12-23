package me.agustinrh.hookrelay.api.dto;

import com.fasterxml.jackson.databind.JsonNode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateEventRequest(
        @NotBlank
        @Size(max = 120)
        @Pattern(regexp = "[A-Za-z0-9._*-]+")
        String type,
        @NotNull JsonNode payload) {
}
