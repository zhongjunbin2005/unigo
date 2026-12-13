package com.unigo.controller;

import com.unigo.exception.GlobalExceptionHandler;
import com.unigo.service.EnrollmentQueryService;
import com.unigo.service.EnrollmentService;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.mockito.Mock;
import org.mockito.junit.MockitoJUnitRunner;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@RunWith(MockitoJUnitRunner.class)
public class EnrollmentControllerTest {
    @Mock
    private EnrollmentService enrollmentService;
    @Mock
    private EnrollmentQueryService enrollmentQueryService;

    private MockMvc mockMvc;

    @Before
    public void setUp() {
        EnrollmentController controller = new EnrollmentController();
        ReflectionTestUtils.setField(controller, "enrollmentService", enrollmentService);
        ReflectionTestUtils.setField(controller, "enrollmentQueryService", enrollmentQueryService);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    public void shouldReturnFriendlyMessageForIllegalArgument() throws Exception {
        when(enrollmentService.enroll(anyLong())).thenThrow(new IllegalArgumentException("不可重复报名"));

        mockMvc.perform(post("/enroll/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("不可重复报名"));
    }

    @Test
    public void shouldHideInternalMessageForUnexpectedException() throws Exception {
        when(enrollmentService.enroll(anyLong())).thenThrow(new NullPointerException("database password"));

        mockMvc.perform(post("/enroll/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("系统繁忙，请稍后重试"));
    }

    @Test
    public void shouldRejectInvalidStatus() throws Exception {
        mockMvc.perform(get("/enroll/list").param("status", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("报名状态不正确"));
    }

    @Test
    public void shouldRejectInvalidParameterFormat() throws Exception {
        mockMvc.perform(get("/enroll/list").param("current", "abc"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.success").value(false))
                .andExpect(jsonPath("$.errorMsg").value("请求参数格式不正确"));
    }
}
