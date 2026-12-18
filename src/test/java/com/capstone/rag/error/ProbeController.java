package com.capstone.rag.error;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import java.util.List;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/** Test-only controller that triggers each error path. */
@RestController
class ProbeController {

  record ProbeBody(@NotBlank String name) {}

  @GetMapping("/probe/validation")
  String validation() {
    throw new ValidationException("bad input", List.of(new FieldIssue("query", "required")));
  }

  @GetMapping("/probe/external")
  String external() {
    throw new ExternalServiceException("upstream failed", new RuntimeException("secret-detail"));
  }

  @GetMapping("/probe/boom")
  String boom() {
    throw new IllegalStateException("db password leaked");
  }

  @GetMapping("/probe/number")
  String number(@RequestParam int n) {
    return "ok " + n;
  }

  @PostMapping("/probe/body")
  String body(@Valid @RequestBody ProbeBody body) {
    return body.name();
  }
}
