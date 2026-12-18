package com.capstone.rag.config;

import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** Token counting for chunk sizing and screening (cl100k estimate; an approximation for Gemini). */
@Configuration
public class TokenizerConfig {

  @Bean
  public TokenCountEstimator tokenCountEstimator() {
    return new JTokkitTokenCountEstimator();
  }
}
