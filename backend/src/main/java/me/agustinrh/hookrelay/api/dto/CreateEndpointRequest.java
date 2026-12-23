package me.agustinrh.hookrelay.api.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.Size;
import java.util.Set;

public record CreateEndpointRequest(
        @NotBlank @Size(max = 2000) String url,
        @Size(max = 200) String description,
        @NotEmpty Set<@NotBlank @Size(max = 120) String> eventTypes,
        @Size(max = 128) String signingSecret) {
}
