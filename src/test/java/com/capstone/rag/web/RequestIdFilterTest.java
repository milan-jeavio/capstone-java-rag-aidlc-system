package com.capstone.rag.web;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

class RequestIdFilterTest {

  private final RequestIdFilter filter = new RequestIdFilter();

  @Test
  void keepsAValidInboundUuid() throws Exception {
    String id = UUID.randomUUID().toString();
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestIdFilter.HEADER, id);
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, new MockFilterChain());

    assertThat(response.getHeader(RequestIdFilter.HEADER)).isEqualTo(id);
  }

  @Test
  void replacesAnInvalidInboundId() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    request.addHeader(RequestIdFilter.HEADER, "abc\nforged");
    MockHttpServletResponse response = new MockHttpServletResponse();

    filter.doFilter(request, response, new MockFilterChain());

    String header = response.getHeader(RequestIdFilter.HEADER);
    assertThat(header).doesNotContain("forged");
    assertThat(UUID.fromString(header)).isNotNull();
  }

  @Test
  void setsHeaderAndMdcDuringChainAndClearsAfter() throws Exception {
    MockHttpServletRequest request = new MockHttpServletRequest();
    MockHttpServletResponse response = new MockHttpServletResponse();
    AtomicReference<String> seen = new AtomicReference<>();

    filter.doFilter(request, response, (req, res) -> seen.set(RequestIdFilter.currentRequestId()));

    assertThat(seen.get()).isEqualTo(response.getHeader(RequestIdFilter.HEADER));
    assertThat(MDC.get("requestId")).isNull();
  }
}
