package com.example.noise.controller;

import com.example.noise.common.BusinessException;
import com.example.noise.mapper.NoiseRecordMapper;
import com.example.noise.service.NoiseRecordService;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;

class NoiseControllerBoundaryTest {

    private final NoiseController controller =
            new NoiseController(mock(NoiseRecordService.class), mock(NoiseRecordMapper.class));

    @Test
    void pageNumberMustBePositive() {
        assertThrows(BusinessException.class, () -> controller.queryPage(
                0, 20, null, null, null, null, null, null, "time_point", "desc"));
        assertThrows(BusinessException.class, () -> controller.searchAdvanced(
                -1, 20, null, null, null, null, null, null, null, null, "time_point", "desc"));
    }

    @Test
    void pageSizeMustBeWithinOneAndOneHundred() {
        assertThrows(BusinessException.class, () -> controller.queryPage(
                1, 0, null, null, null, null, null, null, "time_point", "desc"));
        assertThrows(BusinessException.class, () -> controller.queryPage(
                1, 101, null, null, null, null, null, null, "time_point", "desc"));
    }

    @Test
    void csvExportNeutralizesFormulaPrefixesAndControlCharacterBypasses() {
        assertTrue(NoiseController.csvEscape("=HYPERLINK(\"https://bad.example\")").contains("'"));
        assertTrue(NoiseController.csvEscape("  @SUM(1,1)").contains("'"));
        assertTrue(NoiseController.csvEscape("\t=1+1").contains("'"));
        assertTrue(NoiseController.csvEscape("\r\n=1+1").contains("'"));
        assertEquals("normal", NoiseController.csvEscape("normal"));
        assertTrue(NoiseController.csvEscape("normal,location").startsWith("\""));
    }
}
