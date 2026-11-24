package com.sky.handler;

import com.sky.exception.BaseException;
import com.sky.exception.BusinessException;
import com.sky.result.Result;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.server.ResponseStatusException;

@RestControllerAdvice
public class GlobalExceptionHandler {
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<Void>> businessException(BusinessException ex) {
        return ResponseEntity.status(ex.getStatus()).body(Result.error(ex.getMessage()));
    }

    @ExceptionHandler(ResponseStatusException.class)
    public ResponseEntity<Result<Void>> statusException(ResponseStatusException ex) {
        return ResponseEntity.status(ex.getStatus()).body(Result.error(ex.getReason()));
    }

    @ExceptionHandler(BaseException.class)
    public ResponseEntity<Result<Void>> businessException(BaseException ex) {
        return ResponseEntity.badRequest().body(Result.error(ex.getMessage()));
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class,
            ServletRequestBindingException.class})
    public ResponseEntity<Result<Void>> invalidRequest(Exception ex) {
        return ResponseEntity.badRequest().body(Result.error("请求参数缺失或格式错误"));
    }
}
