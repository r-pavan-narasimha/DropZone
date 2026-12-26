package com.dropzone.common.api;

import com.dropzone.common.DomainFailure;
import com.dropzone.common.api.ApiError.Problem;
import org.springframework.dao.DataAccessException;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.transaction.TransactionException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.NoSuchElementException;

@RestControllerAdvice
public class ApiExceptionHandler {
    @ExceptionHandler(DomainFailure.class)
    ResponseEntity<ApiError> policy(DomainFailure failure) {
        return Problem.valueOf(failure.reason().name()).response();
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ApiError> validation(MethodArgumentNotValidException ex) {
        var fields = ex.getFieldErrors().stream()
                .map(error -> new ApiError.Field(error.getField(),
                        error.getField().equals("lifetimeMinutes") ? "OUT_OF_RANGE" : "INVALID"))
                .distinct().toList();
        ApiError error = Problem.INVALID.body();
        return ResponseEntity.badRequest().body(new ApiError(error.code(), error.message(), error.requestId(), fields));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    ResponseEntity<ApiError> malformed() {
        return Problem.INVALID.response();
    }

    @ExceptionHandler({NoSuchElementException.class, NoResourceFoundException.class})
    ResponseEntity<ApiError> missing() {
        return Problem.MISSING.response();
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    ResponseEntity<ApiError> media() {
        return Problem.MEDIA.response();
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    ResponseEntity<ApiError> method() {
        return Problem.METHOD.response();
    }

    @ExceptionHandler({DataAccessException.class, TransactionException.class})
    ResponseEntity<ApiError> unavailable() {
        return Problem.UNAVAILABLE.response();
    }

    @ExceptionHandler(Exception.class)
    ResponseEntity<ApiError> unexpected() {
        return Problem.INTERNAL.response();
    }
}
