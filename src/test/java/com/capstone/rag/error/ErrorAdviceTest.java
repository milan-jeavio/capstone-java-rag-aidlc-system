package com.capstone.rag.error;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.capstone.rag.web.RequestIdFilter;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@WebMvcTest(ProbeController.class)
@Import({GlobalExceptionHandler.class, RequestIdFilter.class})
@ExtendWith(OutputCaptureExtension.class)
class ErrorAdviceTest {

  private static final String UUID_REGEX =
      "[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}";

  @Autowired MockMvc mvc;

  @Test
  void unknownRouteReturns404Envelope() throws Exception {
    MvcResult result =
        mvc.perform(get("/nope"))
            .andExpect(status().isNotFound())
            .andExpect(jsonPath("$.error.code").value("NOT_FOUND"))
            .andExpect(jsonPath("$.error.details").isEmpty())
            .andExpect(
                jsonPath("$.meta.requestId")
                    .value(org.hamcrest.Matchers.matchesPattern(UUID_REGEX)))
            .andReturn();
    String header = result.getResponse().getHeader("X-Request-Id");
    assertThat(result.getResponse().getContentAsString()).contains(header);
  }

  @Test
  void wrongMethodReturns405Envelope() throws Exception {
    mvc.perform(post("/probe/validation"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void malformedJsonReturns400() throws Exception {
    mvc.perform(post("/probe/body").contentType(MediaType.APPLICATION_JSON).content("{"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
  }

  @Test
  void unknownJsonPropertyReturns400() throws Exception {
    mvc.perform(
            post("/probe/body")
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"a\",\"extra\":1}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"));
  }

  @Test
  void blankNameReturns400WithFieldDetail() throws Exception {
    mvc.perform(
            post("/probe/body").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.details[0].field").value("name"));
  }

  @Test
  void nonNumericParamReturns400WithFieldDetail() throws Exception {
    mvc.perform(get("/probe/number").param("n", "abc"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.details[0].field").value("n"));
  }

  @Test
  void appExceptionKeepsItsStatusCodeAndDetails() throws Exception {
    mvc.perform(get("/probe/validation"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.error.code").value("VALIDATION_ERROR"))
        .andExpect(jsonPath("$.error.details[0].field").value("query"))
        .andExpect(jsonPath("$.error.details[0].issue").value("required"));
  }

  @Test
  void externalFailureReturns502WithoutCauseText() throws Exception {
    MvcResult result =
        mvc.perform(get("/probe/external"))
            .andExpect(status().isBadGateway())
            .andExpect(jsonPath("$.error.code").value("EXTERNAL_SERVICE_ERROR"))
            .andReturn();
    assertThat(result.getResponse().getContentAsString()).doesNotContain("secret-detail");
  }

  @Test
  void unexpectedExceptionReturns500WithGenericMessage() throws Exception {
    MvcResult result =
        mvc.perform(get("/probe/boom"))
            .andExpect(status().isInternalServerError())
            .andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
            .andReturn();
    String body = result.getResponse().getContentAsString();
    assertThat(body)
        .doesNotContain("db password leaked")
        .doesNotContain("at com.")
        .doesNotContain("trace");
  }

  @Test
  void logsClientErrorsAtWarnAndServerErrorsAtError(CapturedOutput output) throws Exception {
    mvc.perform(get("/nope"));
    assertThat(output.getOut()).contains("\"level\":\"WARN\"");
    mvc.perform(get("/probe/boom"));
    assertThat(output.getOut()).contains("\"level\":\"ERROR\"");
  }
}
