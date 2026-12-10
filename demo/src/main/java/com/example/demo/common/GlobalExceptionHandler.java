package com.example.demo.common;

import jakarta.validation.ConstraintViolationException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.validation.FieldError;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingPathVariableException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;


//全局异常处理：业务 code 直接映射为真实 HTTP 状态码。
 //400/401/403/404/409/415/500 一一对应，响应体仍是统一 Result。
 
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    // 业务异常：按 code 映射真实 HTTP 状态码；5xx 类降级为 error 日志
    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Result<?>> handleBusinessException(BusinessException e) {
        HttpStatus status = toHttpStatus(e.getCode());
        if (status.is5xxServerError()) {
            log.error("业务异常(服务端): code={}, message={}", e.getCode(), e.getMessage());
        } else {
            log.warn("业务异常: code={}, message={}", e.getCode(), e.getMessage());
        }
        return ResponseEntity.status(status).body(Result.error(e.getCode(), e.getMessage()));
    }

    // 路径参数类型错误,例如 GET /api/todo/abc
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<Result<?>> handleTypeMismatch(MethodArgumentTypeMismatchException e) {
        log.warn("参数类型错误: name={}, value={}", e.getName(), e.getValue());
        return badRequest("参数格式错误: " + e.getName());
    }

    // 缺少必填的查询参数
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<Result<?>> handleMissingParameter(MissingServletRequestParameterException e) {
        log.warn("缺少参数: {}", e.getParameterName());
        return badRequest("缺少参数: " + e.getParameterName());
    }

    // 缺少路径变量
    @ExceptionHandler(MissingPathVariableException.class)
    public ResponseEntity<Result<?>> handleMissingPathVariable(MissingPathVariableException e) {
        log.warn("缺少路径变量: {}", e.getVariableName());
        return badRequest("缺少路径参数: " + e.getVariableName());
    }

    // 请求体不是合法 JSON,或字段类型不匹配
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<Result<?>> handleUnreadableBody(HttpMessageNotReadableException e) {
        log.warn("请求体解析失败: {}", e.getMessage());
        return badRequest("请求体格式错误");
    }

    // @Valid 校验失败
    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<Result<?>> handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        FieldError fe = e.getBindingResult().getFieldError();
        String detail = (fe == null) ? "请求参数不合法" : fe.getField() + " " + fe.getDefaultMessage();
        log.warn("参数校验失败: {}", detail);
        return badRequest("参数校验失败: " + detail);
    }

    // 方法级校验失败(@Validated + 方法参数上的约束)
    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Result<?>> handleConstraintViolation(ConstraintViolationException e) {
        String detail = e.getConstraintViolations().stream()
                .findFirst()
                .map(v -> v.getPropertyPath() + " " + v.getMessage())
                .orElse("请求参数不合法");
        log.warn("参数校验失败: {}", detail);
        return badRequest("参数校验失败: " + detail);
    }

    // 请求方式异常
    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<Result<?>> handleMethodNotSupported(HttpRequestMethodNotSupportedException e) {
        log.warn("请求方式不支持: {}", e.getMessage());
        HttpHeaders headers = new HttpHeaders();
        if (e.getSupportedHttpMethods() != null) {
            headers.setAllow(e.getSupportedHttpMethods());
        }
        return ResponseEntity.status(HttpStatus.METHOD_NOT_ALLOWED)
                .headers(headers)
                .body(Result.error(405, "请求方式错误"));
    }

    // Content-Type 缺失或不是 application/json
    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<Result<?>> handleMediaTypeNotSupported(HttpMediaTypeNotSupportedException e) {
        String ct = e.getContentType() == null ? "未指定" : e.getContentType().toString();
        log.warn("不支持的 Content-Type: {}", ct);
        return ResponseEntity.status(HttpStatus.UNSUPPORTED_MEDIA_TYPE)
                .body(Result.error(415, "不支持的 Content-Type: " + ct));
    }

    // Accept 无法满足
    @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
    public ResponseEntity<Result<?>> handleMediaTypeNotAcceptable(HttpMediaTypeNotAcceptableException e) {
        log.warn("无法生成客户端可接受的响应格式: {}", e.getMessage());
        return ResponseEntity.status(HttpStatus.NOT_ACCEPTABLE)
                .body(Result.error(406, "无法生成客户端可接受的响应格式"));
    }

    // 接口/静态资源不存在,避免被 500 兜底吞掉
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<Result<?>> handleNoResourceFound(NoResourceFoundException e) {
        log.warn("资源不存在: {}", e.getResourcePath());
        return ResponseEntity.status(HttpStatus.NOT_FOUND)
                .body(Result.error(404, "接口不存在: /" + e.getResourcePath()));
    }

    // 系统兜底异常
    @ExceptionHandler(Exception.class)
    public ResponseEntity<Result<?>> handleException(Exception e) {
        log.error("系统内部异常", e);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(Result.error(500, "系统繁忙，请稍后再试"));
    }

    private static ResponseEntity<Result<?>> badRequest(String message) {
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(Result.error(400, message));
    }

    // 业务 code -> HTTP 状态：未知/非错误 code 一律按 400 处理,避免 valueOf 抛异常
    private static HttpStatus toHttpStatus(Integer code) {
        if (code == null) {
            return HttpStatus.BAD_REQUEST;
        }
        HttpStatus status = HttpStatus.resolve(code);
        return (status != null && status.isError()) ? status : HttpStatus.BAD_REQUEST;
    }
}