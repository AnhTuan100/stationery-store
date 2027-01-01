package com.stationery.store.report;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.time.*;
import org.junit.jupiter.api.Test;
import org.salespointframework.time.BusinessTime;
import org.springframework.ui.ConcurrentModel;

class RevenueControllerTest {
    private final RevenueService service = mock(RevenueService.class);
    private final BusinessTime time = mock(BusinessTime.class);
    private final RevenueController controller = new RevenueController(service, time);

    @Test
    void defaultsToCurrentBusinessMonth() {
        when(time.getTime()).thenReturn(LocalDateTime.of(2026, 12, 23, 10, 0));
        var model = new ConcurrentModel();
        assertThat(controller.view("day", null, model)).isEqualTo("report/revenue");
        verify(service).byDay(YearMonth.of(2026, 12));
        assertThat(model.getAttribute("period")).isEqualTo("2026-12");
    }

    @Test
    void selectsMonthlyReportForChosenYear() {
        controller.view("month", "2025", new ConcurrentModel());
        verify(service).byMonth(Year.of(2025));
        verify(service, never()).byDay(any());
    }

    @Test
    void malformedPeriodReturnsReadableErrorWithoutQueryingOrders() {
        var model = new ConcurrentModel();
        controller.view("day", "2026-13", model);
        assertThat(model.getAttribute("periodError")).asString().contains("tháng hợp lệ");
        assertThat(model.getAttribute("period")).isEqualTo("2026-13");
        verifyNoInteractions(service);
    }

    @Test
    void unknownGroupingDoesNotRunAReport() {
        var model = new ConcurrentModel();
        controller.view("invalid", "2026", model);
        assertThat(model.getAttribute("errorMessage")).isNotNull();
        verifyNoInteractions(service);
    }
}
