package com.example.noise.controller;

import com.example.noise.common.BusinessException;
import com.example.noise.entity.dto.NoiseRecordRequest;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.service.NoiseRecordService;
import com.example.noise.interceptor.LoginInterceptor;
import com.example.noise.util.JwtUtils;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

class NoiseIngestionSecurityTest {
    private static final String DEVICE_TOKEN = "test-device-secret-value";
    private NoiseRecordService noiseRecordService;
    private NoiseController controller;
    private LoginInterceptor interceptor;

    @BeforeEach
    void setUp() {
        noiseRecordService = mock(NoiseRecordService.class);
        controller = new NoiseController(noiseRecordService, mock(NoiseRecordMapper.class));
        interceptor = new LoginInterceptor(DEVICE_TOKEN);
        when(noiseRecordService.createRecord(any(NoiseRecordRequest.class), any(Boolean.class)))
                .thenReturn(42L);
    }

    @Test
    void sensorPostRequiresDeviceTokenAndMarksAuthenticatedRequest() throws Exception {
        MockHttpServletRequest missing = request("POST");
        MockHttpServletResponse missingResponse = new MockHttpServletResponse();
        assertFalse(interceptor.preHandle(missing, missingResponse, new Object()));
        assertEquals(401, missingResponse.getStatus());
        verifyNoInteractions(noiseRecordService);

        MockHttpServletRequest post = request("POST");
        post.addHeader("X-Device-Token", DEVICE_TOKEN);
        post.addHeader("X-Device-Id", "noise-sensor-01");
        assertTrue(interceptor.preHandle(post, new MockHttpServletResponse(), new Object()));
        assertEquals(Boolean.TRUE,
                post.getAttribute(LoginInterceptor.SENSOR_INGEST_AUTHENTICATED_ATTRIBUTE));

        controller.createRecord(new NoiseRecordRequest(), post);
        verify(noiseRecordService).createRecord(
                argThat(dto -> "noise-sensor-01".equals(dto.getDeviceId())), eq(true));
    }

    @Test
    void wrongOrMissingDeviceTokenCannotUseSensorChannel() throws Exception {
        for (String supplied : new String[]{null, "", "wrong-device-secret"}) {
            MockHttpServletRequest request = request("POST");
            if (supplied != null) {
                request.addHeader("X-Device-Token", supplied);
            }
            MockHttpServletResponse response = new MockHttpServletResponse();
            assertFalse(interceptor.preHandle(request, response, new Object()));
            assertEquals(401, response.getStatus());
        }
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void sensorDeviceIdHeaderIsBoundedBeforeDatabaseWrite() throws Exception {
        MockHttpServletRequest request = request("POST");
        request.addHeader("X-Device-Token", DEVICE_TOKEN);
        request.addHeader("X-Device-Id", "D".repeat(51));
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));
        assertThrows(BusinessException.class,
                () -> controller.createRecord(new NoiseRecordRequest(), request));
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void invalidBearerTokenCannotDowngradeToSensorTraffic() throws Exception {
        MockHttpServletRequest request = request("POST");
        request.addHeader("Authorization", "Bearer not-a-valid-token");
        request.addHeader("X-Device-Token", DEVICE_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertFalse(interceptor.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void sensorIngestFailsClosedWhenServerDeviceTokenIsNotConfigured() throws Exception {
        LoginInterceptor unconfigured = new LoginInterceptor("");
        MockHttpServletRequest request = request("POST");
        request.addHeader("X-Device-Token", DEVICE_TOKEN);
        MockHttpServletResponse response = new MockHttpServletResponse();
        assertFalse(unconfigured.preHandle(request, response, new Object()));
        assertEquals(401, response.getStatus());
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void controllerRejectsRequestsThatDidNotPassSensorOrAdminAuthentication() {
        MockHttpServletRequest request = request("POST");
        assertThrows(BusinessException.class,
                () -> controller.createRecord(new NoiseRecordRequest(), request));
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void ordinaryUserTokenCannotUseSensorOrAdministratorManualEntryPath() throws Exception {
        MockHttpServletRequest request = request("POST");
        request.addHeader("Authorization", "Bearer " + JwtUtils.generateToken(7L, "学生"));
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));

        assertThrows(BusinessException.class,
                () -> controller.createRecord(new NoiseRecordRequest(), request));
        verifyNoInteractions(noiseRecordService);
    }

    @Test
    void administratorTokenUsesManualEntryChannel() throws Exception {
        MockHttpServletRequest request = request("POST");
        request.addHeader("Authorization", "Bearer " + JwtUtils.generateToken(1L, "管理员"));
        assertTrue(interceptor.preHandle(request, new MockHttpServletResponse(), new Object()));

        controller.createRecord(new NoiseRecordRequest(), request);
        verify(noiseRecordService).createRecord(any(NoiseRecordRequest.class), eq(false));
    }

    private static MockHttpServletRequest request(String method) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setMethod(method);
        request.setRequestURI("/api/noise/records");
        request.setServletPath("/api/noise/records");
        return request;
    }
}
