package com.example.noise.service.impl;

import com.example.noise.common.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentMatchers;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.mockito.junit.jupiter.MockitoSettings;
import org.mockito.quality.Strictness;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
@MockitoSettings(strictness = Strictness.STRICT_STUBS)
class CcswitchServiceImplTest {

  @Mock
  private RestTemplate restTemplate;

  private CcswitchServiceImpl ccswitchService;

  @BeforeEach
  void setUp() {
    ccswitchService = new CcswitchServiceImpl(restTemplate);
    ReflectionTestUtils.setField(ccswitchService, "baseUrl", "http://ccswitch.test");
  }

  @Test
  void getStatus_shouldCallTypedHealthEndpointAndReturnBody() {
    Map<String, Object> body = new LinkedHashMap<>();
    body.put("status", "ok");
    body.put("model", "deepseek-v4-pro");

    when(restTemplate.exchange(
        eq("http://ccswitch.test/api/health"),
        eq(HttpMethod.GET),
        any(HttpEntity.class),
        anyMapResponseType()
    )).thenReturn(ResponseEntity.ok(body));

    Map<String, Object> result = ccswitchService.getStatus();

    assertThat(result).containsEntry("status", "ok");
    assertThat(result).containsEntry("model", "deepseek-v4-pro");
    verify(restTemplate).exchange(
        eq("http://ccswitch.test/api/health"),
        eq(HttpMethod.GET),
        any(HttpEntity.class),
        anyMapResponseType()
    );
  }

  @Test
  void reloadThresholdRules_shouldReturnEmptyMapWhenBodyIsNull() {
    when(restTemplate.exchange(
        eq("http://ccswitch.test/api/threshold-rules/reload"),
        eq(HttpMethod.POST),
        any(HttpEntity.class),
        anyMapResponseType()
    )).thenReturn(ResponseEntity.ok(null));

    Map<String, Object> result = ccswitchService.reloadThresholdRules();

    assertThat(result).isEqualTo(Collections.emptyMap());
  }

  @Test
  void computeThreshold_shouldThrowBusinessExceptionWhenCcswitchIsDown() {
    when(restTemplate.exchange(
        eq("http://ccswitch.test/api/threshold/compute"),
        eq(HttpMethod.POST),
        any(HttpEntity.class),
        anyMapResponseType()
    )).thenThrow(new RestClientException("connection refused"));

    assertThatThrownBy(() -> ccswitchService.computeThreshold(Map.of("location", "图书馆")))
        .isInstanceOf(BusinessException.class)
        .extracting("code")
        .isEqualTo(7001);
  }

  private ParameterizedTypeReference<Map<String, Object>> anyMapResponseType() {
    return ArgumentMatchers.any();
  }
}
