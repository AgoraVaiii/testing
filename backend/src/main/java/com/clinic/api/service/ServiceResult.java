package com.clinic.api.service;

/** Application outcome returned by a service and translated to HTTP by a controller. */
public record ServiceResult<T>(int status, T body) {
  public static <T> ServiceResult<T> ok(T body) {
    return new ServiceResult<>(200, body);
  }

  public static <T> ServiceResult<T> created(T body) {
    return new ServiceResult<>(201, body);
  }

  public static <T> ServiceResult<T> badRequest(T body) {
    return new ServiceResult<>(400, body);
  }

  public static <T> ServiceResult<T> internalError(T body) {
    return new ServiceResult<>(500, body);
  }
}
