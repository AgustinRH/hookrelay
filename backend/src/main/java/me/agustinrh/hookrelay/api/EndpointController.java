package me.agustinrh.hookrelay.api;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirement;
import jakarta.validation.Valid;
import java.util.List;
import me.agustinrh.hookrelay.api.dto.CreateEndpointRequest;
import me.agustinrh.hookrelay.api.dto.EndpointResponse;
import me.agustinrh.hookrelay.config.RoleConditions;
import me.agustinrh.hookrelay.service.EndpointService;
import org.springframework.context.annotation.Conditional;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/v1/endpoints")
@Conditional(RoleConditions.ApiRole.class)
@SecurityRequirement(name = "apiKey")
public class EndpointController {

    private final EndpointService endpoints;

    public EndpointController(EndpointService endpoints) {
        this.endpoints = endpoints;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Operation(summary = "Register a destination URL, subscribed events, and signing secret")
    public EndpointResponse create(@Valid @RequestBody CreateEndpointRequest request) {
        return endpoints.create(request);
    }

    @GetMapping
    @Operation(summary = "List endpoints for the authenticated tenant")
    public List<EndpointResponse> list() {
        return endpoints.list();
    }
}
