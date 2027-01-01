package com.just.studymate.handler;

import com.just.studymate.constant.MessageConstant;
import com.just.studymate.exception.BaseException;
import com.just.studymate.result.Result;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.http.converter.HttpMessageNotReadableException;

import java.sql.SQLIntegrityConstraintViolationException;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(HttpMessageNotReadableException.class)
    public Result invalidRequestBody(HttpMessageNotReadableException ex) {
        return Result.error(MessageConstant.PARAM_ERROR);
    }

    @ExceptionHandler
    public Result exceptionHandler(BaseException ex) {
        log.error("业务异常：{}", ex.getMessage());
        return Result.error(ex.getMessage());
    }

    @ExceptionHandler
    public Result exceptionHandler(SQLIntegrityConstraintViolationException ex) {
        String message = ex.getMessage();
        if (message.contains("Duplicate entry")) {
            String duplicateValue = message.split(" ")[2];
            log.error("{}已存在", duplicateValue);
            return Result.error(duplicateValue + "已存在");
        }
        log.error("数据库约束异常：{}", message);
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }

    @ExceptionHandler(Exception.class)
    public Result exceptionHandler(Exception ex) {
        log.error("系统异常：", ex);
        return Result.error(MessageConstant.UNKNOWN_ERROR);
    }
}
