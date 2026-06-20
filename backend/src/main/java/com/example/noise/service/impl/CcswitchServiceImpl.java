package com.example.noise.service.impl;

import com.example.noise.common.BusinessException;
import com.example.noise.service.CcswitchService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * ccswitch 配置服务集成实现 — P2
 * 通过 RestTemplate 调用 Flask ccswitch 服务（地址从 application.yml 读取，
 * 默认 http://localhost:5000），所有方法统一 try-catch RestClientException，
 * ccswitch 不可用时抛 BusinessException(7001)。
 */
@Service
public class CcswitchServiceImpl implements CcswitchService {

  private static final Logger log = LoggerFactory.getLogger(CcswitchServiceImpl.class);
  private static final ParameterizedTypeReference<Map<String, Object>> MAP_RESPONSE_TYPE =
      new ParameterizedTypeReference<>() {};

  private final RestTemplate restTemplate;

  /** ccswitch Flask 服务基地址（application.yml 中配置，默认 http://localhost:5000） */
  @Value("${ccswitch.base-url:http://localhost:5000}")
  private String baseUrl;

  public CcswitchServiceImpl(RestTemplateBuilder restTemplateBuilder) {
    this(restTemplateBuilder.build());
  }

  CcswitchServiceImpl(RestTemplate restTemplate) {
    this.restTemplate = restTemplate;
  }

  @Override
  public Map<String, Object> getStatus() {
    return exchange(
        "/api/health",
        HttpMethod.GET,
        null,
        7001,
        "ccswitch 服务不可用",
        "ccswitch 服务不可用（GET /api/health）"
    );
  }

  @Override
  public Map<String, Object> reloadConfig() {
    return exchange(
        "/api/config/reload",
        HttpMethod.POST,
        null,
        7002,
        "配置重载失败",
        "ccswitch 配置重载失败（POST /api/config/reload）"
    );
  }

  @Override
  public Map<String, Object> getThresholdRules() {
    return exchange(
        "/api/threshold-rules",
        HttpMethod.GET,
        null,
        7001,
        "ccswitch 服务不可用",
        "获取 ccswitch 阈值规则失败（GET /api/threshold-rules）"
    );
  }

  @Override
  public Map<String, Object> reloadThresholdRules() {
    return exchange(
        "/api/threshold-rules/reload",
        HttpMethod.POST,
        null,
        7001,
        "ccswitch 服务不可用",
        "ccswitch 阈值规则重载失败（POST /api/threshold-rules/reload）"
    );
  }

  @Override
  public Map<String, Object> computeThreshold(Map<String, Object> request) {
    return exchange(
        "/api/threshold/compute",
        HttpMethod.POST,
        request,
        7001,
        "ccswitch 服务不可用",
        "ccswitch 阈值计算失败（POST /api/threshold/compute）"
    );
  }

  @Override
  public Map<String, Object> batchComputeThreshold(Map<String, Object> request) {
    return exchange(
        "/api/threshold/batch-compute",
        HttpMethod.POST,
        request,
        7001,
        "ccswitch 服务不可用",
        "ccswitch 批量阈值计算失败（POST /api/threshold/batch-compute）"
    );
  }

  @Override
  public Map<String, Object> updateAreaConfig(Map<String, Object> config) {
    return exchange(
        "/api/threshold/area-config",
        HttpMethod.PUT,
        config,
        7001,
        "ccswitch 服务不可用",
        "ccswitch 更新区域自适应参数失败（PUT /api/threshold/area-config）"
    );
  }

  @Override
  public Map<String, Object> getAreaConfig() {
    return exchange(
        "/api/threshold/area-config",
        HttpMethod.GET,
        null,
        7001,
        "ccswitch 服务不可用",
        "查询 ccswitch 区域自适应参数失败（GET /api/threshold/area-config）"
    );
  }

  private Map<String, Object> exchange(
      String path,
      HttpMethod method,
      Map<String, Object> body,
      int errorCode,
      String errorMessage,
      String logMessage
  ) {
    try {
      HttpEntity<?> entity = createEntity(body);
      ResponseEntity<Map<String, Object>> response =
          restTemplate.exchange(baseUrl + path, method, entity, MAP_RESPONSE_TYPE);
      return extractBody(response);
    } catch (RestClientException e) {
      log.warn("{}: {}", logMessage, e.getMessage());
      throw new BusinessException(errorCode, errorMessage);
    }
  }

  private HttpEntity<?> createEntity(Map<String, Object> body) {
    HttpHeaders headers = new HttpHeaders();
    if (body == null) {
      return new HttpEntity<>(headers);
    }
    return new HttpEntity<>(body, headers);
  }

  /**
   * 从 ResponseEntity 提取 Map 体，null 时返回空 Map。
   */
  private Map<String, Object> extractBody(ResponseEntity<Map<String, Object>> response) {
    if (response == null || response.getBody() == null) {
      return Collections.emptyMap();
    }
    // 保证返回有序 Map 便于调试
    return new LinkedHashMap<>(response.getBody());
  }
}
