package com.capstone.rag.web;

/** Success envelope: {@code { "data": ..., "meta": { "requestId": "..." } }}. */
public record ApiResponse<T>(T data, Meta meta) {

  public static <T> ApiResponse<T> of(T data) {
    return new ApiResponse<>(data, new Meta(RequestIdFilter.currentRequestId()));
  }
}
