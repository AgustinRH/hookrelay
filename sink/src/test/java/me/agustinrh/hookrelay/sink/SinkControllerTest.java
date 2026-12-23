package me.agustinrh.hookrelay.sink;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
class SinkControllerTest {

    @Autowired
    private MockMvc mvc;

    @Test
    void keepsAnEarlierDemoSecretValidAfterAnotherSessionRegisters() throws Exception {
        register("whsec_first_session");
        register("whsec_second_session");

        String timestamp = Long.toString(Instant.now().getEpochSecond());
        String body = "{\"invoiceId\":\"inv_1\"}";
        String signature = "t=" + timestamp + ",v1="
                + HmacVerifier.sign("whsec_first_session", timestamp, "evt_shared", body);

        mvc.perform(post("/hooks")
                        .contentType(MediaType.APPLICATION_JSON)
                        .header("X-HookRelay-Timestamp", timestamp)
                        .header("X-HookRelay-Event-Id", "evt_shared")
                        .header("X-HookRelay-Signature", signature)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.signatureValid").value(true));
    }

    private void register(String secret) throws Exception {
        mvc.perform(post("/control")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"mode\":\"OK\",\"delayMs\":0,\"secret\":\"" + secret + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.secret").value(""));
    }
}
